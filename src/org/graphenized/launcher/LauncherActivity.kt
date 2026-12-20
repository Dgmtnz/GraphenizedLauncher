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

package org.graphenized.launcher

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.BatteryManager
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import org.graphenized.launcher.data.AgendaState
import org.graphenized.launcher.data.AppEntry
import org.graphenized.launcher.data.AppRepository
import org.graphenized.launcher.data.CalendarRepository
import org.graphenized.launcher.data.LauncherPrefs
import org.graphenized.launcher.data.NotesRepository
import org.graphenized.launcher.data.SwipeAction
import org.graphenized.launcher.system.PlatformBridge
import org.graphenized.launcher.system.SystemActions
import org.graphenized.launcher.ui.DrawerView
import org.graphenized.launcher.ui.HomeView
import org.graphenized.launcher.ui.HorizontalPagerView
import org.graphenized.launcher.ui.ProductivityView
import org.graphenized.launcher.ui.SettingsSheetView
import org.graphenized.launcher.ui.ThemePalette

class LauncherActivity : Activity() {
    private lateinit var prefs: LauncherPrefs
    private lateinit var appRepository: AppRepository
    private lateinit var notesRepository: NotesRepository
    private lateinit var calendarRepository: CalendarRepository
    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var appWidgetHost: AppWidgetHost

    private lateinit var rootContainer: FrameLayout
    private lateinit var pagerView: HorizontalPagerView
    private lateinit var productivityView: ProductivityView
    private lateinit var homeView: HomeView
    private lateinit var settingsView: SettingsSheetView
    private lateinit var drawerView: DrawerView

    private var currentPalette: ThemePalette = ThemePalette.AMOLED_BLACK
    private var receiverRegistered = false
    private var accessibilityDisclosureDismissed = false
    private var pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var pendingWidgetInfo: AppWidgetProviderInfo? = null

    private val backInvokedCallback = OnBackInvokedCallback {
        handleBackNavigation()
    }

    private val appSnapshotListener: (AppRepository.Snapshot) -> Unit = { snapshot ->
        homeView.updateSnapshot(snapshot)
        drawerView.updateSnapshot(snapshot)
        settingsView.updateSnapshot(snapshot)
    }

    private val agendaListener: (AgendaState) -> Unit = { state ->
        productivityView.renderAgenda(state)
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> updateBatteryFromIntent(intent)
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                -> {
                    homeView.refreshDate()
                    calendarRepository.reloadNow()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)

        prefs = LauncherPrefs.get(this)
        appRepository = AppRepository(this, prefs)
        notesRepository = NotesRepository(this)
        calendarRepository = CalendarRepository(this)
        appWidgetManager = AppWidgetManager.getInstance(applicationContext)
        appWidgetHost = AppWidgetHost(applicationContext, APPWIDGET_HOST_ID)

        buildViews()
        setContentView(rootContainer)
        applyThemeAndLayout()

        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            backInvokedCallback,
        )

        appRepository.addListener(appSnapshotListener)
        appRepository.start()

        calendarRepository.addListener(agendaListener)
        notesRepository.loadAll { notes ->
            productivityView.renderNotes(notes)
        }
        productivityView.rebuildWidgets(appWidgetHost, appWidgetManager)
    }

    override fun onStart() {
        super.onStart()
        try {
            appWidgetHost.startListening()
        } catch (_: Exception) {
        }
        calendarRepository.start()
        registerSystemReceiver()
        homeView.refreshDate()
    }

    override fun onResume() {
        super.onResume()
        homeView.refreshDate()
        if (settingsView.isOpen) {
            settingsView.refreshValues()
        }
        updateStatusBarVisibility()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            updateStatusBarVisibility()
        }
    }

    override fun onStop() {
        super.onStop()
        try {
            appWidgetHost.stopListening()
        } catch (_: Exception) {
        }
        calendarRepository.stop()
        unregisterSystemReceiver()
    }

    override fun onDestroy() {
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backInvokedCallback)
        appRepository.removeListener(appSnapshotListener)
        calendarRepository.removeListener(agendaListener)
        appRepository.stop()
        notesRepository.close()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (drawerView.isOpen) drawerView.close()
        if (settingsView.isOpen) settingsView.close()
        productivityView.hideQuickCapture()
        pagerView.snapToPage(HorizontalPagerView.PAGE_HOME, animate = true)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyThemeAndLayout()
        homeView.refreshDate()
    }

    @Deprecated("Handled via OnBackInvokedCallback")
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        handleBackNavigation()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (
            requestCode == REQUEST_CALENDAR_PERM &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            calendarRepository.onPermissionGranted()
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQUEST_BIND_WIDGET -> {
                val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
                    ?: pendingWidgetId
                val info = if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    appWidgetManager.getAppWidgetInfo(id) ?: pendingWidgetInfo
                } else {
                    null
                }
                clearPendingWidget()
                if (resultCode == RESULT_OK && id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    completeOrConfigureWidget(id, info)
                } else if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    appWidgetHost.deleteAppWidgetId(id)
                }
            }

            REQUEST_CONFIGURE_WIDGET -> {
                val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
                    ?: pendingWidgetId
                clearPendingWidget()
                if (resultCode == RESULT_OK && id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    prefs.addWidgetId(id)
                    productivityView.rebuildWidgets(appWidgetHost, appWidgetManager)
                } else if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    appWidgetHost.deleteAppWidgetId(id)
                }
            }
        }
    }

    private fun buildViews() {
        rootContainer = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }

        productivityView = ProductivityView(
            context = this,
            prefs = prefs,
            onRequestCalendarPermission = {
                requestPermissions(
                    arrayOf(Manifest.permission.READ_CALENDAR),
                    REQUEST_CALENDAR_PERM,
                )
            },
            onSaveNote = { id, body ->
                notesRepository.upsert(id, body) { notes ->
                    productivityView.renderNotes(notes)
                }
            },
            onToggleNotePin = { id ->
                notesRepository.togglePin(id) { notes ->
                    productivityView.renderNotes(notes)
                }
            },
            onDeleteNote = { id ->
                notesRepository.delete(id) { notes ->
                    productivityView.renderNotes(notes)
                }
            },
            onAddWidgetRequested = ::showWidgetPickerDialog,
            onRemoveWidget = ::removeWidget,
            onStaleWidgetDetected = ::cleanupStaleWidget,
            onRequestIme = ::setImeVisible,
        )

        homeView = HomeView(
            context = this,
            prefs = prefs,
            onPickFavorite = { slotIndex ->
                drawerView.open(DrawerView.Mode.PickFavorite(slotIndex))
                updateStatusBarVisibility()
            },
            onOpenSettings = {
                settingsView.open()
                updateStatusBarVisibility()
            },
            onDoubleTapSleep = {
                performAccessibilityAction { SystemActions.goToSleep(this) }
            },
        )

        pagerView = HorizontalPagerView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            addView(productivityView)
            addView(homeView)
            onSwipeUpFromHome = {
                drawerView.open(DrawerView.Mode.Launch)
                updateStatusBarVisibility()
            }
            onSwipeDownFromHome = {
                performAccessibilityAction { SystemActions.expandNotifications(this@LauncherActivity) }
            }
            onTwoFingerSwipeDown = {
                performAccessibilityAction { SystemActions.expandQuickSettings(this@LauncherActivity) }
            }
            onSwipeLeftFromHome = ::executeSwipeLeftAction
            onPageChanged = { page ->
                if (page == HorizontalPagerView.PAGE_HOME) {
                    productivityView.hideQuickCapture()
                } else {
                    calendarRepository.reloadNow()
                }
                updateStatusBarVisibility()
            }
        }

        settingsView = SettingsSheetView(
            context = this,
            prefs = prefs,
            onPrefsChanged = ::applyThemeAndLayout,
            onPickSwipeLeftApp = {
                drawerView.open(DrawerView.Mode.PickSwipeLeftApp)
                updateStatusBarVisibility()
            },
            onOpenHiddenApps = {
                drawerView.open(DrawerView.Mode.HiddenApps)
                updateStatusBarVisibility()
            },
            onOpenAccessibilitySettings = ::handleAccessibilitySettingsClick,
        ).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            onClosed = {
                updateStatusBarVisibility()
            }
        }

        drawerView = DrawerView(
            context = this,
            prefs = prefs,
            onFavoritesChanged = {
                homeView.refreshLayout()
            },
            onSwipeLeftChanged = {
                settingsView.refreshValues()
            },
            onAppsMetadataChanged = {
                appRepository.reloadNow()
            },
            onRequestIme = ::setImeVisible,
        ).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            onClosed = {
                if (settingsView.isOpen) {
                    settingsView.refreshValues()
                }
                updateStatusBarVisibility()
            }
        }

        rootContainer.addView(pagerView)
        rootContainer.addView(settingsView)
        rootContainer.addView(drawerView)

        rootContainer.setOnApplyWindowInsetsListener { _, insets ->
            val sysBars = insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
            val ime = insets.getInsets(WindowInsets.Type.ime())
            val bottomWithIme = maxOf(sysBars.bottom, ime.bottom)

            homeView.applyInsets(sysBars.top, sysBars.bottom)
            productivityView.applyInsets(sysBars.top, bottomWithIme)
            settingsView.applyInsets(sysBars.top, sysBars.bottom)
            drawerView.applyInsets(sysBars.top, bottomWithIme)
            insets
        }
    }

    private fun applyThemeAndLayout() {
        val palette = ThemePalette.forMode(prefs.themeMode)
        currentPalette = palette

        if (palette.showWallpaper) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(palette.background))
        }

        val lightFlags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(
            if (palette.isLight) lightFlags else 0,
            lightFlags,
        )

        rootContainer.setBackgroundColor(palette.background)
        homeView.applyTheme(palette)
        productivityView.applyTheme(palette)
        drawerView.applyTheme(palette)
        settingsView.applyTheme(palette)
        updateStatusBarVisibility()
    }

    private fun updateStatusBarVisibility() {
        val controller = window.insetsController ?: return
        controller.systemBarsBehavior =
            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        val onHomeOnly = pagerView.currentPage == HorizontalPagerView.PAGE_HOME &&
            !drawerView.isOpen &&
            !settingsView.isOpen
        if (!prefs.showStatusBar && onHomeOnly) {
            controller.hide(WindowInsets.Type.statusBars())
        } else {
            controller.show(WindowInsets.Type.statusBars())
        }
    }

    private fun handleBackNavigation() {
        when {
            drawerView.isOpen -> drawerView.close()
            settingsView.isOpen -> settingsView.close()
            pagerView.currentPage != HorizontalPagerView.PAGE_HOME -> {
                productivityView.hideQuickCapture()
                pagerView.snapToPage(HorizontalPagerView.PAGE_HOME, animate = true)
            }
            // Already on Home: consume Back cleanly.
        }
    }

    private fun executeSwipeLeftAction() {
        when (prefs.swipeLeftAction) {
            SwipeAction.CAMERA -> SystemActions.openCamera(this)

            SwipeAction.APP -> {
                val pkg = prefs.swipeLeftAppPkg
                val cls = prefs.swipeLeftAppClass
                val serial = prefs.swipeLeftAppUser
                if (pkg.isEmpty() || cls.isEmpty()) return
                val key = AppEntry.makeKey(pkg, cls, serial)
                val entry = appRepository.snapshot.byKey[key]
                if (entry != null) {
                    SystemActions.launchApp(this, entry)
                } else {
                    SystemActions.launchComponent(this, pkg, cls, serial)
                }
            }

            SwipeAction.RED_MOON -> {
                if (!PlatformBridge.IS_ROM_BUILD) return
                val enabled = SystemActions.toggleRedMoon(this)
                val msg = if (enabled) R.string.toast_red_moon_on else R.string.toast_red_moon_off
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }

            SwipeAction.CPU_UNDERCLOCK -> {
                if (!PlatformBridge.IS_ROM_BUILD) return
                val enabled = SystemActions.toggleCpuUnderclock(this)
                val msg = if (enabled) R.string.toast_underclock_on else R.string.toast_underclock_off
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }

            SwipeAction.QUICK_SETTINGS -> {
                performAccessibilityAction { SystemActions.expandQuickSettings(this) }
            }

            SwipeAction.NONE -> Unit
        }
    }

    private fun handleAccessibilitySettingsClick() {
        if (PlatformBridge.isAccessibilityEnabled(this)) {
            PlatformBridge.openAccessibilitySettings(this)
        } else {
            showAccessibilityDisclosureDialog(fromGesture = false)
        }
    }

    private fun performAccessibilityAction(action: () -> Boolean) {
        if (action()) return
        if (
            !PlatformBridge.IS_ROM_BUILD &&
            !PlatformBridge.isAccessibilityEnabled(this) &&
            !accessibilityDisclosureDismissed
        ) {
            showAccessibilityDisclosureDialog(fromGesture = true)
        }
    }

    private fun showAccessibilityDisclosureDialog(fromGesture: Boolean) {
        AlertDialog.Builder(this, currentPalette.dialogThemeRes)
            .setTitle(R.string.accessibility_disclosure_title)
            .setMessage(R.string.accessibility_disclosure_body)
            .setPositiveButton(R.string.accessibility_disclosure_enable) { _, _ ->
                PlatformBridge.openAccessibilitySettings(this)
            }
            .setNegativeButton(R.string.accessibility_disclosure_later) { _, _ ->
                if (fromGesture) {
                    accessibilityDisclosureDismissed = true
                }
            }
            .setOnCancelListener {
                if (fromGesture) {
                    accessibilityDisclosureDismissed = true
                }
            }
            .show()
    }

    private fun setImeVisible(target: View?, visible: Boolean) {
        if (visible) {
            target?.requestFocus()
            val controller = target?.windowInsetsController ?: window.insetsController
            controller?.show(WindowInsets.Type.ime())
            if (target != null && !target.hasFocus()) {
                target.post {
                    target.requestFocus()
                    (target.windowInsetsController ?: window.insetsController)
                        ?.show(WindowInsets.Type.ime())
                }
            }
        } else {
            val controller = target?.windowInsetsController ?: window.insetsController
            controller?.hide(WindowInsets.Type.ime())
        }
    }

    private fun registerSystemReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        try {
            val sticky = registerReceiver(systemReceiver, filter, RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
            if (sticky != null) {
                updateBatteryFromIntent(sticky)
            }
        } catch (_: Exception) {
        }
    }

    private fun unregisterSystemReceiver() {
        if (!receiverRegistered) return
        receiverRegistered = false
        try {
            unregisterReceiver(systemReceiver)
        } catch (_: Exception) {
        }
    }

    private fun updateBatteryFromIntent(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level >= 0 && scale > 0) {
            val pct = (level * 100) / scale
            homeView.updateBattery(pct)
        }
    }

    private fun showWidgetPickerDialog() {
        val providers = try {
            appWidgetManager.installedProviders
        } catch (_: Exception) {
            emptyList()
        }
        if (providers.isEmpty()) {
            Toast.makeText(this, R.string.widget_no_providers, Toast.LENGTH_SHORT).show()
            return
        }

        val pm = packageManager
        data class ProviderChoice(
            val info: AppWidgetProviderInfo,
            val appName: String,
            val widgetLabel: String,
        ) {
            val display: String
                get() = if (widgetLabel.equals(appName, ignoreCase = true) || widgetLabel.isBlank()) {
                    appName
                } else {
                    "$appName — $widgetLabel"
                }
        }

        val choices = providers.map { info ->
            val pkg = info.provider.packageName
            val appName = try {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(appInfo).toString().trim()
            } catch (_: Exception) {
                pkg.substringAfterLast('.')
            }
            val widgetLabel = try {
                info.loadLabel(pm).trim()
            } catch (_: Exception) {
                ""
            }
            ProviderChoice(info, appName.ifBlank { pkg }, widgetLabel)
        }.sortedWith(
            compareBy<ProviderChoice> { it.appName.lowercase() }
                .thenBy { it.widgetLabel.lowercase() },
        )

        val labels = Array(choices.size) { choices[it].display }
        AlertDialog.Builder(this, currentPalette.dialogThemeRes)
            .setTitle(R.string.widget_picker_title)
            .setItems(labels) { _, which ->
                startAddWidget(choices[which].info)
            }
            .show()
    }

    @Suppress("DEPRECATION")
    private fun startAddWidget(provider: AppWidgetProviderInfo) {
        val id = appWidgetHost.allocateAppWidgetId()
        val bound = try {
            appWidgetManager.bindAppWidgetIdIfAllowed(id, provider.profile, provider.provider, null)
        } catch (_: Exception) {
            false
        }

        if (bound) {
            completeOrConfigureWidget(id, provider)
            return
        }

        pendingWidgetId = id
        pendingWidgetInfo = provider
        val bindIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, provider.profile)
        }
        try {
            startActivityForResult(bindIntent, REQUEST_BIND_WIDGET)
        } catch (_: ActivityNotFoundException) {
            clearPendingWidget()
            appWidgetHost.deleteAppWidgetId(id)
            Toast.makeText(this, R.string.widget_add_failed, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            clearPendingWidget()
            appWidgetHost.deleteAppWidgetId(id)
            Toast.makeText(this, R.string.widget_add_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun completeOrConfigureWidget(id: Int, info: AppWidgetProviderInfo?) {
        if (info?.configure != null) {
            pendingWidgetId = id
            pendingWidgetInfo = info
            try {
                appWidgetHost.startAppWidgetConfigureActivityForResult(
                    this,
                    id,
                    0,
                    REQUEST_CONFIGURE_WIDGET,
                    null,
                )
            } catch (_: Exception) {
                clearPendingWidget()
                appWidgetHost.deleteAppWidgetId(id)
                Toast.makeText(this, R.string.widget_add_failed, Toast.LENGTH_SHORT).show()
            }
            return
        }

        prefs.addWidgetId(id)
        productivityView.rebuildWidgets(appWidgetHost, appWidgetManager)
    }

    private fun removeWidget(appWidgetId: Int) {
        prefs.removeWidgetId(appWidgetId)
        appWidgetHost.deleteAppWidgetId(appWidgetId)
        productivityView.rebuildWidgets(appWidgetHost, appWidgetManager)
    }

    private fun cleanupStaleWidget(appWidgetId: Int) {
        prefs.removeWidgetId(appWidgetId)
        try {
            appWidgetHost.deleteAppWidgetId(appWidgetId)
        } catch (_: Exception) {
        }
    }

    private fun clearPendingWidget() {
        pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        pendingWidgetInfo = null
    }

    companion object {
        private const val APPWIDGET_HOST_ID = 0x4756
        private const val REQUEST_CALENDAR_PERM = 1001
        private const val REQUEST_BIND_WIDGET = 1002
        private const val REQUEST_CONFIGURE_WIDGET = 1003
    }
}
