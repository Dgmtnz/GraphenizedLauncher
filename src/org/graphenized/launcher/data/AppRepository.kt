/*
 * Copyright (C) 2026 GraphenizedLineage
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.graphenized.launcher.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

class AppRepository(
    context: Context,
    private val prefs: LauncherPrefs = LauncherPrefs.get(context),
) {
    data class Snapshot(
        val allApps: List<AppEntry>,
        val visibleApps: List<AppEntry>,
        val hiddenApps: List<AppEntry>,
        val byKey: Map<String, AppEntry>,
    ) {
        companion object {
            val EMPTY = Snapshot(emptyList(), emptyList(), emptyList(), emptyMap())
        }
    }

    private val appContext: Context = context.applicationContext
    private val launcherApps: LauncherApps? = appContext.getSystemService(LauncherApps::class.java)
    private val userManager: UserManager? = appContext.getSystemService(UserManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(Snapshot) -> Unit>()

    @Volatile
    private var executor: ExecutorService? = null

    @Volatile
    private var started = false

    @Volatile
    private var hasLoaded = false

    @Volatile
    var snapshot: Snapshot = Snapshot.EMPTY
        private set

    private val debouncedReloadRunnable = Runnable {
        reloadNow()
    }

    private val launcherCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String?, user: UserHandle?) {
            scheduleReload()
        }

        override fun onPackageAdded(packageName: String?, user: UserHandle?) {
            scheduleReload()
        }

        override fun onPackageChanged(packageName: String?, user: UserHandle?) {
            scheduleReload()
        }

        override fun onPackagesAvailable(
            packageNames: Array<out String>?,
            user: UserHandle?,
            replacing: Boolean,
        ) {
            scheduleReload()
        }

        override fun onPackagesUnavailable(
            packageNames: Array<out String>?,
            user: UserHandle?,
            replacing: Boolean,
        ) {
            scheduleReload()
        }

        override fun onPackagesSuspended(packageNames: Array<out String>?, user: UserHandle?) {
            scheduleReload()
        }

        override fun onPackagesUnsuspended(packageNames: Array<out String>?, user: UserHandle?) {
            scheduleReload()
        }
    }

    private val profileReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            scheduleReload()
        }
    }

    fun addListener(listener: (Snapshot) -> Unit) {
        listeners.add(listener)
        if (hasLoaded) {
            val current = snapshot
            mainHandler.post {
                if (listeners.contains(listener)) {
                    listener(current)
                }
            }
        }
    }

    fun removeListener(listener: (Snapshot) -> Unit) {
        listeners.remove(listener)
    }

    fun start() {
        if (started) return
        started = true

        ensureExecutor()
        try {
            launcherApps?.registerCallback(launcherCallback, mainHandler)
        } catch (_: SecurityException) {
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_PROFILE_ACCESSIBLE)
            addAction(Intent.ACTION_PROFILE_INACCESSIBLE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                addAction(Intent.ACTION_PROFILE_ADDED)
                addAction(Intent.ACTION_PROFILE_REMOVED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                addAction(Intent.ACTION_PROFILE_AVAILABLE)
                addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
            }
        }
        try {
            appContext.registerReceiver(profileReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } catch (_: Exception) {
        }

        reloadNow()
    }

    fun stop() {
        if (!started) return
        started = false
        mainHandler.removeCallbacks(debouncedReloadRunnable)

        try {
            launcherApps?.unregisterCallback(launcherCallback)
        } catch (_: Exception) {
        }
        try {
            appContext.unregisterReceiver(profileReceiver)
        } catch (_: Exception) {
        }

        val exec = executor
        executor = null
        exec?.shutdown()
    }

    fun reloadNow() {
        mainHandler.removeCallbacks(debouncedReloadRunnable)
        val exec = if (started) ensureExecutor() else executor ?: return
        try {
            exec.execute {
                val loaded = loadSnapshot()
                mainHandler.post {
                    if (!started) return@post
                    snapshot = loaded
                    hasLoaded = true
                    for (listener in listeners) {
                        listener(loaded)
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
        }
    }

    private fun scheduleReload() {
        if (!started) return
        mainHandler.removeCallbacks(debouncedReloadRunnable)
        mainHandler.postDelayed(debouncedReloadRunnable, RELOAD_DEBOUNCE_MS)
    }

    @Synchronized
    private fun ensureExecutor(): ExecutorService {
        val current = executor
        if (current != null && !current.isShutdown) return current
        return Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "AppRepository").apply { isDaemon = true }
        }.also { executor = it }
    }

    private fun loadSnapshot(): Snapshot {
        val la = launcherApps ?: return Snapshot.EMPTY
        val um = userManager ?: return Snapshot.EMPTY

        val hiddenKeys = prefs.hiddenApps
        val customLabels = prefs.customLabels

        val profiles = try {
            um.userProfiles
        } catch (_: SecurityException) {
            listOf(Process.myUserHandle())
        }

        val myUser = Process.myUserHandle()
        val selfPackage = appContext.packageName
        val allApps = ArrayList<AppEntry>(128)
        for (user in profiles) {
            val isWorkProfile: Boolean
            val isPrivateProfile: Boolean
            val userSerial: Long

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                val userInfo = try {
                    la.getLauncherUserInfo(user)
                } catch (_: SecurityException) {
                    null
                }
                val userType = userInfo?.userType
                isWorkProfile = userType == UserManager.USER_TYPE_PROFILE_MANAGED
                isPrivateProfile = userType == UserManager.USER_TYPE_PROFILE_PRIVATE
                userSerial = userInfo?.userSerialNumber?.toLong()
                    ?: um.getSerialNumberForUser(user)
            } else {
                isWorkProfile = user != myUser
                isPrivateProfile = false
                userSerial = um.getSerialNumberForUser(user)
            }

            if (isPrivateProfile) {
                val quiet = try {
                    um.isQuietModeEnabled(user)
                } catch (_: SecurityException) {
                    true
                }
                val unlocked = try {
                    um.isUserUnlocked(user)
                } catch (_: SecurityException) {
                    false
                }
                if (quiet || !unlocked) {
                    continue
                }
            }

            if (userSerial < 0L) continue

            val activities = try {
                la.getActivityList(null, user)
            } catch (_: SecurityException) {
                continue
            }

            for (info in activities) {
                val component = info.componentName
                val pkg = component.packageName
                if (pkg == selfPackage) continue
                val cls = component.className
                val key = AppEntry.makeKey(pkg, cls, userSerial)

                val originalLabel = info.label?.toString()?.trim().orEmpty().ifEmpty { pkg }
                val customLabel = customLabels[key]
                val displayLabel = if (!customLabel.isNullOrBlank()) customLabel else originalLabel
                val normalizedLabel = AppSearchIndex.normalize(displayLabel)
                val words = AppSearchIndex.extractWords(normalizedLabel)
                val initials = AppSearchIndex.buildInitials(words)

                allApps.add(
                    AppEntry(
                        packageName = pkg,
                        className = cls,
                        userHandle = user,
                        userSerial = userSerial,
                        originalLabel = originalLabel,
                        displayLabel = displayLabel,
                        normalizedLabel = normalizedLabel,
                        words = words,
                        initials = initials,
                        isWorkProfile = isWorkProfile,
                        isPrivateProfile = isPrivateProfile,
                    )
                )
            }
        }

        allApps.sortWith(
            compareBy<AppEntry> { it.sortKey }
                .thenBy { it.packageName }
                .thenBy { it.className }
                .thenBy { it.userSerial }
        )

        val visibleApps = ArrayList<AppEntry>(allApps.size)
        val hiddenApps = ArrayList<AppEntry>()
        val byKey = LinkedHashMap<String, AppEntry>(allApps.size)

        for (entry in allApps) {
            byKey[entry.key] = entry
            if (hiddenKeys.contains(entry.key)) {
                hiddenApps.add(entry)
            } else {
                visibleApps.add(entry)
            }
        }

        return Snapshot(
            allApps = allApps,
            visibleApps = visibleApps,
            hiddenApps = hiddenApps,
            byKey = byKey,
        )
    }

    companion object {
        private const val RELOAD_DEBOUNCE_MS = 150L
    }
}
