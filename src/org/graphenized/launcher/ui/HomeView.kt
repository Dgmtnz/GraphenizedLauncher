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
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.text.InputType
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import org.graphenized.launcher.R
import org.graphenized.launcher.data.AppRepository
import org.graphenized.launcher.data.FavoriteSlot
import org.graphenized.launcher.data.LauncherPrefs
import org.graphenized.launcher.system.SystemActions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeView(
    context: Context,
    private val prefs: LauncherPrefs,
    private val onPickFavorite: (slotIndex: Int) -> Unit,
    private val onOpenSettings: () -> Unit,
    private val onDoubleTapSleep: () -> Unit,
) : LinearLayout(context) {

    private val headerContainer: LinearLayout
    private val clockView: TextClock
    private val dateBatteryView: TextView
    private val favoritesRegion: LinearLayout
    private val favoritesContainer: LinearLayout

    private val padHorizontal = dp(context, 28)
    private val baseTopPad = dp(context, 36)
    private val baseBottomPad = dp(context, 40)
    private val topAlignedFavoritesPad = dp(context, 28)

    private var insetTop = 0
    private var insetBottom = 0
    private var batteryPercent = -1
    private var palette: ThemePalette = ThemePalette.AMOLED_BLACK
    private var snapshot: AppRepository.Snapshot = AppRepository.Snapshot.EMPTY

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onDoubleTap(e: MotionEvent): Boolean {
                onDoubleTapSleep()
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                onOpenSettings()
            }
        },
    )

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.TRANSPARENT)
        applyPadding()

        headerContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

        clockView = TextClock(context).apply {
            format24Hour = "HH:mm"
            format12Hour = "h:mm"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 56f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            includeFontPadding = false
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            setOnClickListener { SystemActions.openClock(context) }
            setOnLongClickListener {
                onOpenSettings()
                true
            }
        }

        dateBatteryView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            includeFontPadding = false
            setPadding(0, dp(context, 6), 0, dp(context, 6))
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            setOnClickListener { SystemActions.openCalendar(context) }
            setOnLongClickListener {
                onOpenSettings()
                true
            }
        }

        headerContainer.addView(clockView)
        headerContainer.addView(dateBatteryView)
        addView(headerContainer)

        favoritesRegion = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }

        favoritesContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        favoritesRegion.addView(favoritesContainer)
        addView(favoritesRegion)

        refreshDateAndBattery()
        refreshLayout()
    }

    fun applyInsets(top: Int, bottom: Int) {
        insetTop = top
        insetBottom = bottom
        applyPadding()
    }

    fun applyTheme(palette: ThemePalette) {
        this.palette = palette
        clockView.setTextColor(palette.textPrimary)
        dateBatteryView.setTextColor(palette.textSecondary)
        refreshLayout()
    }

    fun updateSnapshot(snapshot: AppRepository.Snapshot) {
        this.snapshot = snapshot
        refreshLayout()
    }

    fun updateBattery(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        if (clamped == batteryPercent) return
        batteryPercent = clamped
        refreshDateAndBattery()
    }

    fun refreshDate() {
        refreshDateAndBattery()
    }

    fun refreshLayout() {
        val horizontalGravity = when (prefs.homeAlignment) {
            LauncherPrefs.ALIGN_CENTER -> Gravity.CENTER_HORIZONTAL
            LauncherPrefs.ALIGN_END -> Gravity.END
            else -> Gravity.START
        }
        val verticalAlignment = prefs.homeVerticalAlignment
        val verticalGravity = when (verticalAlignment) {
            LauncherPrefs.VALIGN_TOP -> Gravity.TOP
            LauncherPrefs.VALIGN_CENTER -> Gravity.CENTER_VERTICAL
            else -> Gravity.BOTTOM
        }
        headerContainer.gravity = horizontalGravity
        favoritesRegion.gravity = verticalGravity
        favoritesRegion.setPadding(
            0,
            if (verticalAlignment == LauncherPrefs.VALIGN_TOP) topAlignedFavoritesPad else 0,
            0,
            0,
        )
        favoritesContainer.gravity = horizontalGravity

        val count = prefs.favoriteCount
        val slotTextSizeSp = textSizeSpForScale(prefs.textSizeScale)
        val slotPadV = dp(context, 10)
        val slotPadH = dp(context, 4)
        val emptyColor = (palette.textSecondary and 0x00FFFFFF) or (0x8C shl 24)

        favoritesContainer.removeAllViews()
        for (index in 0 until count) {
            val slot = prefs.getFavorite(index)
            val entry = if (slot.isEmpty) null else snapshot.byKey[slot.appKey]

            val itemView = TextView(context).apply {
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                setPadding(slotPadH, slotPadV, slotPadH, slotPadV)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, slotTextSizeSp)
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                gravity = horizontalGravity
                background = makeRippleBackground(palette.rippleColor, cornerRadiusPx = dpF(context, 8f))

                if (slot.isEmpty) {
                    text = context.getString(R.string.tap_to_assign)
                    setTextColor(emptyColor)
                    setOnClickListener { onPickFavorite(index) }
                    setOnLongClickListener {
                        onOpenSettings()
                        true
                    }
                } else {
                    text = slot.customLabel.ifBlank {
                        entry?.displayLabel ?: fallbackLabel(slot)
                    }
                    setTextColor(palette.textPrimary)
                    setOnClickListener { view ->
                        val bounds = Rect()
                        view.getGlobalVisibleRect(bounds)
                        if (entry != null) {
                            SystemActions.launchApp(context, entry, bounds)
                        } else {
                            SystemActions.launchComponent(
                                context,
                                slot.packageName,
                                slot.className,
                                slot.userSerial,
                                bounds,
                            )
                        }
                    }
                    setOnLongClickListener {
                        showFavoriteOptionsDialog(index, slot, entry?.displayLabel)
                        true
                    }
                }
            }
            favoritesContainer.addView(itemView)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = gestureDetector.onTouchEvent(event)

    private fun applyPadding() {
        setPadding(
            padHorizontal,
            insetTop + baseTopPad,
            padHorizontal,
            insetBottom + baseBottomPad,
        )
    }

    private fun refreshDateAndBattery() {
        val locale = Locale.getDefault()
        val pattern = DateFormat.getBestDateTimePattern(locale, "EEEMMMd")
        val dateText = SimpleDateFormat(pattern, locale).format(Date())
        dateBatteryView.text = if (batteryPercent >= 0) {
            context.getString(R.string.date_battery_format, dateText, batteryPercent)
        } else {
            dateText
        }
    }

    private fun fallbackLabel(slot: FavoriteSlot): String {
        val cls = slot.className.substringAfterLast('.')
        return cls.ifBlank { slot.packageName.substringAfterLast('.') }
    }

    private fun showFavoriteOptionsDialog(index: Int, slot: FavoriteSlot, resolvedLabel: String?) {
        val title = slot.customLabel.ifBlank { resolvedLabel ?: fallbackLabel(slot) }
        val items = arrayOf(
            context.getString(R.string.favorite_dialog_change),
            context.getString(R.string.favorite_dialog_rename),
            context.getString(R.string.favorite_dialog_clear),
        )
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setTitle(title)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> onPickFavorite(index)
                    1 -> showRenameFavoriteDialog(index, slot, resolvedLabel)
                    2 -> {
                        prefs.clearFavorite(index)
                        refreshLayout()
                    }
                }
            }
            .show()
    }

    private fun showRenameFavoriteDialog(index: Int, slot: FavoriteSlot, resolvedLabel: String?) {
        val input = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            hint = context.getString(R.string.rename_hint)
            setText(slot.customLabel.ifBlank { resolvedLabel.orEmpty() })
            setSelection(text.length)
        }
        val container = FrameLayout(context).apply {
            val hPad = dp(context, 20)
            val vPad = dp(context, 8)
            setPadding(hPad, vPad, hPad, vPad)
            addView(input)
        }
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setTitle(R.string.favorite_dialog_rename)
            .setView(container)
            .setPositiveButton(R.string.action_save) { _, _ ->
                val cleaned = input.text.toString().trim()
                val nextLabel = if (cleaned == resolvedLabel) "" else cleaned
                prefs.setFavorite(index, slot.copy(customLabel = nextLabel))
                refreshLayout()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }
}
