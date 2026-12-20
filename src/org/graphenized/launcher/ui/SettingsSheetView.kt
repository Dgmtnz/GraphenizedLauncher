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

package org.graphenized.launcher.ui

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.graphenized.launcher.R
import org.graphenized.launcher.data.AppEntry
import org.graphenized.launcher.data.AppRepository
import org.graphenized.launcher.data.LauncherPrefs
import org.graphenized.launcher.data.SwipeAction
import org.graphenized.launcher.system.PlatformBridge

class SettingsSheetView(
    context: Context,
    private val prefs: LauncherPrefs,
    private val onPrefsChanged: () -> Unit,
    private val onPickSwipeLeftApp: () -> Unit,
    private val onOpenHiddenApps: () -> Unit,
    private val onOpenAccessibilitySettings: () -> Unit,
) : LinearLayout(context) {

    var onClosed: (() -> Unit)? = null

    val isOpen: Boolean
        get() = visibility == VISIBLE

    private val backButton: TextView
    private val titleView: TextView
    private val topDivider: View
    private val listContainer: LinearLayout

    private val rows = ArrayList<SettingRow>()
    private val dividers = ArrayList<View>()

    private val rowFavorites: SettingRow
    private val rowAlignment: SettingRow
    private val rowVerticalAlignment: SettingRow
    private val rowTextSize: SettingRow
    private val rowTheme: SettingRow
    private val rowStatusBar: SettingRow
    private val rowAutoKeyboard: SettingRow
    private val rowAutoLaunch: SettingRow
    private val rowSwipeLeft: SettingRow
    private val rowAccessibility: SettingRow?
    private val rowHiddenApps: SettingRow
    private val rowWallpaper: SettingRow

    private var palette: ThemePalette = ThemePalette.AMOLED_BLACK
    private var snapshot: AppRepository.Snapshot = AppRepository.Snapshot.EMPTY
    private var insetTop = 0
    private var insetBottom = 0

    private class SettingRow(
        val container: LinearLayout,
        val labelView: TextView,
        val valueView: TextView,
    )

    init {
        orientation = VERTICAL
        visibility = GONE
        isClickable = true
        isFocusable = true

        val topBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 8), dp(context, 6), dp(context, 20), dp(context, 6))
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(context, 56),
            )
        }

        backButton = TextView(context).apply {
            text = "←"
            contentDescription = context.getString(R.string.cd_back)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            layoutParams = LayoutParams(dp(context, 48), dp(context, 48))
            setOnClickListener { close() }
        }

        titleView = TextView(context).apply {
            text = context.getString(R.string.settings_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(context, 8), 0, 0, 0)
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        topBar.addView(backButton)
        topBar.addView(titleView)
        addView(topBar)

        topDivider = View(context).apply {
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(context, 1).coerceAtLeast(1),
            )
        }
        addView(topDivider)

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        listContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = FrameLayoutParamsCompat.matchWrap()
        }
        scroll.addView(listContainer)
        addView(scroll)

        rowFavorites = addSettingRow(R.string.setting_favorites) { showFavoritesDialog() }
        rowAlignment = addSettingRow(R.string.setting_alignment) { showAlignmentDialog() }
        rowVerticalAlignment = addSettingRow(R.string.settings_vertical_alignment) {
            showVerticalAlignmentDialog()
        }
        rowTextSize = addSettingRow(R.string.setting_text_size) { showTextSizeDialog() }
        rowTheme = addSettingRow(R.string.setting_theme) { showThemeDialog() }
        rowStatusBar = addSettingRow(R.string.settings_status_bar) {
            prefs.showStatusBar = !prefs.showStatusBar
            refreshValues()
            onPrefsChanged()
        }
        addSectionDivider()
        rowAutoKeyboard = addSettingRow(R.string.setting_auto_keyboard) {
            prefs.autoShowKeyboard = !prefs.autoShowKeyboard
            refreshValues()
            onPrefsChanged()
        }
        rowAutoLaunch = addSettingRow(R.string.setting_auto_launch) {
            prefs.autoLaunchSingleMatch = !prefs.autoLaunchSingleMatch
            refreshValues()
            onPrefsChanged()
        }
        rowSwipeLeft = addSettingRow(R.string.setting_swipe_left) { showSwipeLeftDialog() }
        rowAccessibility = if (!PlatformBridge.IS_ROM_BUILD) {
            addSettingRow(R.string.setting_accessibility) { onOpenAccessibilitySettings() }
        } else {
            null
        }
        addSectionDivider()
        rowHiddenApps = addSettingRow(R.string.setting_hidden_apps) { onOpenHiddenApps() }
        rowWallpaper = addSettingRow(R.string.setting_wallpaper) { openWallpaperPicker() }

        refreshValues()
    }

    fun applyInsets(top: Int, bottom: Int) {
        insetTop = top
        insetBottom = bottom
        setPadding(0, insetTop, 0, insetBottom)
    }

    fun applyTheme(palette: ThemePalette) {
        this.palette = palette
        setBackgroundColor(palette.overlayBackground)
        backButton.setTextColor(palette.textPrimary)
        backButton.background = makeRippleBackground(palette.rippleColor, cornerRadiusPx = dpF(context, 24f))
        titleView.setTextColor(palette.textPrimary)
        topDivider.setBackgroundColor(palette.divider)

        for (div in dividers) {
            div.setBackgroundColor(palette.divider)
        }
        for (row in rows) {
            row.container.background = makeRippleBackground(palette.rippleColor)
            row.labelView.setTextColor(palette.textPrimary)
            row.valueView.setTextColor(palette.textSecondary)
        }
    }

    fun updateSnapshot(snapshot: AppRepository.Snapshot) {
        this.snapshot = snapshot
        refreshValues()
    }

    fun open() {
        refreshValues()
        visibility = VISIBLE
    }

    fun close() {
        if (visibility != VISIBLE) return
        visibility = GONE
        onClosed?.invoke()
    }

    fun refreshValues() {
        rowFavorites.valueView.text = prefs.favoriteCount.toString()

        rowAlignment.valueView.text = context.getString(
            when (prefs.homeAlignment) {
                LauncherPrefs.ALIGN_CENTER -> R.string.align_center
                LauncherPrefs.ALIGN_END -> R.string.align_end
                else -> R.string.align_start
            },
        )

        rowVerticalAlignment.valueView.text = context.getString(
            when (prefs.homeVerticalAlignment) {
                LauncherPrefs.VALIGN_TOP -> R.string.valign_top
                LauncherPrefs.VALIGN_CENTER -> R.string.valign_center
                else -> R.string.valign_bottom
            },
        )

        rowTextSize.valueView.text = context.getString(
            when (prefs.textSizeScale) {
                LauncherPrefs.TEXT_SIZE_SMALL -> R.string.size_small
                LauncherPrefs.TEXT_SIZE_LARGE -> R.string.size_large
                else -> R.string.size_medium
            },
        )

        rowTheme.valueView.text = context.getString(
            when (prefs.themeMode) {
                LauncherPrefs.THEME_DARK -> R.string.theme_dark
                LauncherPrefs.THEME_LIGHT -> R.string.theme_light
                else -> R.string.theme_amoled
            },
        )

        rowStatusBar.valueView.text = context.getString(
            if (prefs.showStatusBar) R.string.status_bar_visible else R.string.status_bar_hidden_home,
        )

        rowAutoKeyboard.valueView.text = context.getString(
            if (prefs.autoShowKeyboard) R.string.value_on else R.string.value_off,
        )
        rowAutoLaunch.valueView.text = context.getString(
            if (prefs.autoLaunchSingleMatch) R.string.value_on else R.string.value_off,
        )

        rowSwipeLeft.valueView.text = formatSwipeLeftValue()
        rowAccessibility?.valueView?.text = context.getString(
            if (PlatformBridge.isAccessibilityEnabled(context)) R.string.value_on else R.string.value_off,
        )
        rowHiddenApps.valueView.text = snapshot.hiddenApps.size.toString()
        rowWallpaper.valueView.text = ""
    }

    private fun formatSwipeLeftValue(): String = when (prefs.swipeLeftAction) {
        SwipeAction.CAMERA -> context.getString(R.string.swipe_camera)
        SwipeAction.APP -> {
            val pkg = prefs.swipeLeftAppPkg
            val cls = prefs.swipeLeftAppClass
            if (pkg.isEmpty() || cls.isEmpty()) {
                context.getString(R.string.swipe_app)
            } else {
                val key = AppEntry.makeKey(pkg, cls, prefs.swipeLeftAppUser)
                val label = snapshot.byKey[key]?.displayLabel
                    ?: pkg.substringAfterLast('.')
                context.getString(R.string.swipe_app_selected, label)
            }
        }
        SwipeAction.RED_MOON -> if (PlatformBridge.IS_ROM_BUILD) {
            context.getString(R.string.swipe_red_moon)
        } else {
            context.getString(R.string.swipe_none)
        }
        SwipeAction.CPU_UNDERCLOCK -> if (PlatformBridge.IS_ROM_BUILD) {
            context.getString(R.string.swipe_cpu_underclock)
        } else {
            context.getString(R.string.swipe_none)
        }
        SwipeAction.QUICK_SETTINGS -> context.getString(R.string.swipe_quick_settings)
        SwipeAction.NONE -> context.getString(R.string.swipe_none)
    }

    private fun addSettingRow(labelRes: Int, onClick: () -> Unit): SettingRow {
        val rowContainer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(context, 56)
            setPadding(dp(context, 24), dp(context, 14), dp(context, 24), dp(context, 14))
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            setOnClickListener { onClick() }
        }

        val label = TextView(context).apply {
            text = context.getString(labelRes)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val value = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.END
            setPadding(dp(context, 12), 0, 0, 0)
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

        rowContainer.addView(label)
        rowContainer.addView(value)
        listContainer.addView(rowContainer)

        return SettingRow(rowContainer, label, value).also { rows.add(it) }
    }

    private fun addSectionDivider() {
        val div = View(context).apply {
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(context, 1).coerceAtLeast(1),
            ).apply {
                marginStart = dp(context, 24)
                marginEnd = dp(context, 24)
                topMargin = dp(context, 4)
                bottomMargin = dp(context, 4)
            }
        }
        listContainer.addView(div)
        dividers.add(div)
    }

    private fun showFavoritesDialog() {
        val options = Array(LauncherPrefs.MAX_FAVORITES + 1) { it.toString() }
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setTitle(R.string.setting_favorites)
            .setSingleChoiceItems(options, prefs.favoriteCount) { dialog, which ->
                prefs.favoriteCount = which
                refreshValues()
                onPrefsChanged()
                dialog.dismiss()
            }
            .show()
    }

    private fun showAlignmentDialog() {
        val options = arrayOf(
            context.getString(R.string.align_start),
            context.getString(R.string.align_center),
            context.getString(R.string.align_end),
        )
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setTitle(R.string.setting_alignment)
            .setSingleChoiceItems(options, prefs.homeAlignment) { dialog, which ->
                prefs.homeAlignment = which
                refreshValues()
                onPrefsChanged()
                dialog.dismiss()
            }
            .show()
    }

    private fun showVerticalAlignmentDialog() {
        val options = arrayOf(
            context.getString(R.string.valign_top),
            context.getString(R.string.valign_center),
            context.getString(R.string.valign_bottom),
        )
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setTitle(R.string.settings_vertical_alignment)
            .setSingleChoiceItems(options, prefs.homeVerticalAlignment) { dialog, which ->
                prefs.homeVerticalAlignment = which
                refreshValues()
                onPrefsChanged()
                dialog.dismiss()
            }
            .show()
    }

    private fun showTextSizeDialog() {
        val options = arrayOf(
            context.getString(R.string.size_small),
            context.getString(R.string.size_medium),
            context.getString(R.string.size_large),
        )
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setTitle(R.string.setting_text_size)
            .setSingleChoiceItems(options, prefs.textSizeScale) { dialog, which ->
                prefs.textSizeScale = which
                refreshValues()
                onPrefsChanged()
                dialog.dismiss()
            }
            .show()
    }

    private fun showThemeDialog() {
        val options = arrayOf(
            context.getString(R.string.theme_amoled),
            context.getString(R.string.theme_dark),
            context.getString(R.string.theme_light),
        )
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setTitle(R.string.setting_theme)
            .setSingleChoiceItems(options, prefs.themeMode) { dialog, which ->
                prefs.themeMode = which
                refreshValues()
                onPrefsChanged()
                dialog.dismiss()
            }
            .show()
    }

    private fun showSwipeLeftDialog() {
        val actions = ArrayList<SwipeAction>(6).apply {
            add(SwipeAction.CAMERA)
            add(SwipeAction.APP)
            if (PlatformBridge.IS_ROM_BUILD) {
                add(SwipeAction.RED_MOON)
                add(SwipeAction.CPU_UNDERCLOCK)
            }
            add(SwipeAction.QUICK_SETTINGS)
            add(SwipeAction.NONE)
        }
        val labels = Array(actions.size) { index ->
            when (actions[index]) {
                SwipeAction.CAMERA -> context.getString(R.string.swipe_camera)
                SwipeAction.APP -> context.getString(R.string.swipe_app)
                SwipeAction.RED_MOON -> context.getString(R.string.swipe_red_moon)
                SwipeAction.CPU_UNDERCLOCK -> context.getString(R.string.swipe_cpu_underclock)
                SwipeAction.QUICK_SETTINGS -> context.getString(R.string.swipe_quick_settings)
                SwipeAction.NONE -> context.getString(R.string.swipe_none)
            }
        }
        val currentIdx = actions.indexOf(prefs.swipeLeftAction).coerceAtLeast(0)
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setTitle(R.string.setting_swipe_left)
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                val chosen = actions[which]
                dialog.dismiss()
                if (chosen == SwipeAction.APP) {
                    onPickSwipeLeftApp()
                } else {
                    prefs.swipeLeftAction = chosen
                    refreshValues()
                    onPrefsChanged()
                }
            }
            .show()
    }

    private fun openWallpaperPicker() {
        try {
            val intent = Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), null)
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        }
    }

    private object FrameLayoutParamsCompat {
        fun matchWrap(): android.widget.FrameLayout.LayoutParams =
            android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
    }
}
