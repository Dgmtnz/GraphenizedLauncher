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

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

sealed class AgendaState {
    data object PermissionRequired : AgendaState()
    data class Loaded(val events: List<AgendaEvent>) : AgendaState()
}

class CalendarRepository(context: Context) {
    private val appContext: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(AgendaState) -> Unit>()

    @Volatile
    private var executor: ExecutorService? = null

    @Volatile
    private var started = false

    @Volatile
    private var observerRegistered = false

    @Volatile
    var state: AgendaState = AgendaState.PermissionRequired
        private set

    private val debouncedReloadRunnable = Runnable {
        reloadNow()
    }

    private val contentObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            scheduleReload()
        }
    }

    fun hasCalendarPermission(): Boolean =
        appContext.checkSelfPermission(Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun addListener(listener: (AgendaState) -> Unit) {
        listeners.add(listener)
        val current = state
        mainHandler.post {
            if (listeners.contains(listener)) {
                listener(current)
            }
        }
    }

    fun removeListener(listener: (AgendaState) -> Unit) {
        listeners.remove(listener)
    }

    fun start() {
        if (started) return
        started = true
        ensureExecutor()
        registerObserverIfPermitted()
        reloadNow()
    }

    fun onPermissionGranted() {
        if (started) {
            registerObserverIfPermitted()
        }
        reloadNow()
    }

    fun stop() {
        if (!started) return
        started = false
        mainHandler.removeCallbacks(debouncedReloadRunnable)

        if (observerRegistered) {
            observerRegistered = false
            try {
                appContext.contentResolver.unregisterContentObserver(contentObserver)
            } catch (_: Exception) {
            }
        }

        val exec = executor
        executor = null
        exec?.shutdown()
    }

    fun reloadNow() {
        mainHandler.removeCallbacks(debouncedReloadRunnable)
        if (!hasCalendarPermission()) {
            dispatchState(AgendaState.PermissionRequired)
            return
        }
        if (started && !observerRegistered) {
            registerObserverIfPermitted()
        }

        val exec = if (started) ensureExecutor() else executor ?: return
        try {
            exec.execute {
                val loaded = queryUpcomingEvents()
                mainHandler.post {
                    if (!started) return@post
                    dispatchState(loaded)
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

    private fun registerObserverIfPermitted() {
        if (observerRegistered || !hasCalendarPermission()) return
        try {
            appContext.contentResolver.registerContentObserver(
                CalendarContract.Events.CONTENT_URI,
                true,
                contentObserver,
            )
            observerRegistered = true
        } catch (_: SecurityException) {
            observerRegistered = false
        }
    }

    private fun dispatchState(next: AgendaState) {
        state = next
        for (listener in listeners) {
            listener(next)
        }
    }

    @Synchronized
    private fun ensureExecutor(): ExecutorService {
        val current = executor
        if (current != null && !current.isShutdown) return current
        return Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "CalendarRepository").apply { isDaemon = true }
        }.also { executor = it }
    }

    private fun queryUpcomingEvents(): AgendaState {
        if (!hasCalendarPermission()) {
            return AgendaState.PermissionRequired
        }

        val nowMillis = System.currentTimeMillis()
        val (windowStart, windowEnd) = AgendaFormatter.queryWindowMillis(nowMillis, DAYS_AHEAD)

        val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uriBuilder, windowStart)
        ContentUris.appendId(uriBuilder, windowEnd)

        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.DISPLAY_COLOR,
        )
        val selection =
            "${CalendarContract.Instances.VISIBLE} = 1 AND ${CalendarContract.Instances.STATUS} != ?"
        val selectionArgs = arrayOf(CalendarContract.Instances.STATUS_CANCELED.toString())
        val sortOrder =
            "${CalendarContract.Instances.BEGIN} ASC, ${CalendarContract.Instances.ALL_DAY} DESC"

        val events = ArrayList<AgendaEvent>(MAX_EVENTS)
        return try {
            appContext.contentResolver.query(
                uriBuilder.build(),
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_ID)
                val titleIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
                val beginIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
                val endIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.END)
                val allDayIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.ALL_DAY)
                val colorIdx = cursor.getColumnIndexOrThrow(CalendarContract.Instances.DISPLAY_COLOR)

                while (cursor.moveToNext() && events.size < MAX_EVENTS) {
                    val event = AgendaEvent(
                        eventId = cursor.getLong(idIdx),
                        title = cursor.getString(titleIdx)?.trim().orEmpty(),
                        startMillis = cursor.getLong(beginIdx),
                        endMillis = cursor.getLong(endIdx),
                        allDay = cursor.getInt(allDayIdx) != 0,
                        color = cursor.getInt(colorIdx),
                    )
                    if (AgendaFormatter.isEventRelevant(event, nowMillis)) {
                        events.add(event)
                    }
                }
            }
            AgendaState.Loaded(events)
        } catch (_: SecurityException) {
            AgendaState.PermissionRequired
        } catch (_: Exception) {
            AgendaState.Loaded(emptyList())
        }
    }

    companion object {
        private const val DAYS_AHEAD = 3L
        private const val MAX_EVENTS = 6
        private const val RELOAD_DEBOUNCE_MS = 200L
    }
}
