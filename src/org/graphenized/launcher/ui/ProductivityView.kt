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
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.SizeF
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.graphenized.launcher.R
import org.graphenized.launcher.data.AgendaFormatter
import org.graphenized.launcher.data.AgendaState
import org.graphenized.launcher.data.LauncherPrefs
import org.graphenized.launcher.data.NoteItem
import org.graphenized.launcher.system.SystemActions
import java.util.Locale

class ProductivityView(
    context: Context,
    private val prefs: LauncherPrefs,
    private val onRequestCalendarPermission: () -> Unit,
    private val onSaveNote: (id: Long?, body: String) -> Unit,
    private val onToggleNotePin: (id: Long) -> Unit,
    private val onDeleteNote: (id: Long) -> Unit,
    private val onAddWidgetRequested: () -> Unit,
    private val onRemoveWidget: (appWidgetId: Int) -> Unit,
    private val onStaleWidgetDetected: (appWidgetId: Int) -> Unit,
    private val onRequestIme: (target: View?, show: Boolean) -> Unit,
) : ScrollView(context) {

    private val rootColumn: LinearLayout
    private val divider1: View
    private val divider2: View

    private val agendaTitle: TextView
    private val agendaAddBtn: TextView
    private val agendaListContainer: LinearLayout

    private val notesTitle: TextView
    private val notesAddBtn: TextView
    private val quickCaptureRow: LinearLayout
    private val quickCaptureInput: EditText
    private val quickCaptureSaveBtn: TextView
    private val notesListContainer: LinearLayout

    private val widgetsTitle: TextView
    private val widgetsAddBtn: TextView
    private val widgetsContainer: LinearLayout

    private val padHorizontal = dp(context, 20)
    private val baseTopPad = dp(context, 20)
    private val baseBottomPad = dp(context, 32)
    private val widgetCards = ArrayList<WidgetCardChrome>()

    private var insetTop = 0
    private var insetBottom = 0
    private var palette: ThemePalette = ThemePalette.AMOLED_BLACK
    private var currentAgenda: AgendaState = AgendaState.PermissionRequired
    private var currentNotes: List<NoteItem> = emptyList()

    private class WidgetCardChrome(
        val card: LinearLayout,
        val titleView: TextView,
        val menuBtn: TextView,
        val divider: View,
    )

    init {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
        isFillViewport = true
        clipToPadding = false
        setBackgroundColor(Color.TRANSPARENT)

        rootColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        addView(rootColumn)

        // Section 1: Calendar / Agenda
        val (agendaHeader, aTitle, aAdd) = createSectionHeader(
            titleRes = R.string.section_agenda,
            addDescRes = R.string.cd_add_event,
            onAdd = { SystemActions.openNewCalendarEvent(context) },
        )
        agendaTitle = aTitle
        agendaAddBtn = aAdd
        rootColumn.addView(agendaHeader)

        agendaListContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        rootColumn.addView(agendaListContainer)

        divider1 = createDivider()
        rootColumn.addView(divider1)

        // Section 2: Quick Notes
        val (notesHeader, nTitle, nAdd) = createSectionHeader(
            titleRes = R.string.section_notes,
            addDescRes = R.string.cd_add_note,
            onAdd = { toggleQuickCapture() },
        )
        notesTitle = nTitle
        notesAddBtn = nAdd
        rootColumn.addView(notesHeader)

        quickCaptureInput = EditText(context).apply {
            hint = context.getString(R.string.note_input_hint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 4
            val pH = dp(context, 12)
            val pV = dp(context, 10)
            setPadding(pH, pV, pH, pV)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        quickCaptureSaveBtn = TextView(context).apply {
            text = context.getString(R.string.action_save)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            val pH = dp(context, 14)
            val pV = dp(context, 10)
            setPadding(pH, pV, pH, pV)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(context, 8)
            }
            setOnClickListener { submitQuickNote() }
        }

        quickCaptureRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            visibility = GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(context, 10)
            }
            addView(quickCaptureInput)
            addView(quickCaptureSaveBtn)
        }
        rootColumn.addView(quickCaptureRow)

        notesListContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        rootColumn.addView(notesListContainer)

        divider2 = createDivider()
        rootColumn.addView(divider2)

        // Section 3: Native Widgets
        val (widgetsHeader, wTitle, wAdd) = createSectionHeader(
            titleRes = R.string.section_widgets,
            addDescRes = R.string.cd_add_widget,
            onAdd = onAddWidgetRequested,
        )
        widgetsTitle = wTitle
        widgetsAddBtn = wAdd
        rootColumn.addView(widgetsHeader)

        widgetsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        rootColumn.addView(widgetsContainer)

        applyPadding()
        renderAgenda(currentAgenda)
        renderNotes(currentNotes)
    }

    fun applyInsets(top: Int, bottom: Int) {
        insetTop = top
        insetBottom = bottom
        applyPadding()
    }

    fun hideQuickCapture() {
        if (quickCaptureRow.visibility == VISIBLE) {
            quickCaptureRow.visibility = GONE
            quickCaptureInput.clearFocus()
            onRequestIme(quickCaptureInput, false)
        }
    }

    fun applyTheme(palette: ThemePalette) {
        this.palette = palette
        val radius = dpF(context, 10f)
        val stroke = dp(context, 1).coerceAtLeast(1)

        agendaTitle.setTextColor(palette.textSecondary)
        notesTitle.setTextColor(palette.textSecondary)
        widgetsTitle.setTextColor(palette.textSecondary)

        for (btn in arrayOf(agendaAddBtn, notesAddBtn, widgetsAddBtn)) {
            btn.setTextColor(palette.textPrimary)
            btn.background = makeRippleBackground(palette.rippleColor, cornerRadiusPx = dpF(context, 20f))
        }

        divider1.setBackgroundColor(palette.divider)
        divider2.setBackgroundColor(palette.divider)

        quickCaptureInput.setTextColor(palette.textPrimary)
        quickCaptureInput.setHintTextColor(palette.textSecondary)
        quickCaptureInput.background = makeSurfaceBox(palette.surface, palette.divider, stroke, radius)

        quickCaptureSaveBtn.setTextColor(palette.accent)
        quickCaptureSaveBtn.background = makeRippleBackground(
            rippleColor = palette.rippleColor,
            fillColor = palette.surface,
            cornerRadiusPx = radius,
            strokeColor = palette.divider,
            strokeWidthPx = stroke,
        )

        for (chrome in widgetCards) {
            chrome.card.background = makeSurfaceBox(palette.surface, palette.divider, stroke, radius)
            chrome.titleView.setTextColor(palette.textSecondary)
            chrome.menuBtn.setTextColor(palette.textSecondary)
            chrome.menuBtn.background = makeRippleBackground(palette.rippleColor, cornerRadiusPx = dpF(context, 6f))
            chrome.divider.setBackgroundColor(palette.divider)
        }

        renderAgenda(currentAgenda)
        renderNotes(currentNotes)
    }

    fun renderAgenda(state: AgendaState) {
        currentAgenda = state
        agendaListContainer.removeAllViews()

        when (state) {
            is AgendaState.PermissionRequired -> {
                val prompt = TextView(context).apply {
                    text = context.getString(R.string.enable_calendar_access)
                    setTextColor(palette.textSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    val pH = dp(context, 12)
                    val pV = dp(context, 12)
                    setPadding(pH, pV, pH, pV)
                    background = makeRippleBackground(
                        rippleColor = palette.rippleColor,
                        fillColor = palette.surface,
                        cornerRadiusPx = dpF(context, 10f),
                        strokeColor = palette.divider,
                        strokeWidthPx = dp(context, 1).coerceAtLeast(1),
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                    setOnClickListener { onRequestCalendarPermission() }
                }
                agendaListContainer.addView(prompt)
            }

            is AgendaState.Loaded -> {
                if (state.events.isEmpty()) {
                    agendaListContainer.addView(createEmptyLabel(R.string.no_upcoming_events))
                    return
                }

                val is24Hour = DateFormat.is24HourFormat(context)
                val locale = Locale.getDefault()
                val now = System.currentTimeMillis()
                val todayLabel = context.getString(R.string.agenda_today)
                val tomorrowLabel = context.getString(R.string.agenda_tomorrow)
                val allDayLabel = context.getString(R.string.agenda_all_day)
                val barWidth = dp(context, 3)
                val rowPadV = dp(context, 8)

                for (event in state.events.take(MAX_AGENDA_EVENTS)) {
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(context, 4), rowPadV, dp(context, 4), rowPadV)
                        background = makeRippleBackground(palette.rippleColor, cornerRadiusPx = dpF(context, 8f))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        )
                        setOnClickListener {
                            SystemActions.openCalendarEvent(
                                context,
                                event.eventId,
                                event.startMillis,
                                event.endMillis,
                            )
                        }
                    }

                    val bar = View(context).apply {
                        val barColor = if (event.color != 0) event.color else palette.accent
                        background = makeSurfaceBox(barColor, Color.TRANSPARENT, 0, dpF(context, 2f))
                        layoutParams = LinearLayout.LayoutParams(barWidth, dp(context, 34)).apply {
                            marginEnd = dp(context, 12)
                        }
                    }

                    val textCol = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1f,
                        )
                    }

                    val titleView = TextView(context).apply {
                        text = event.title.ifBlank { context.getString(R.string.untitled_event) }
                        setTextColor(palette.textPrimary)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                        isSingleLine = true
                        ellipsize = TextUtils.TruncateAt.END
                        includeFontPadding = false
                    }

                    val timeView = TextView(context).apply {
                        text = AgendaFormatter.formatEventTime(
                            event = event,
                            nowMillis = now,
                            is24Hour = is24Hour,
                            locale = locale,
                            todayLabel = todayLabel,
                            tomorrowLabel = tomorrowLabel,
                            allDayLabel = allDayLabel,
                        )
                        setTextColor(palette.textSecondary)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        isSingleLine = true
                        ellipsize = TextUtils.TruncateAt.END
                        includeFontPadding = false
                        setPadding(0, dp(context, 2), 0, 0)
                    }

                    textCol.addView(titleView)
                    textCol.addView(timeView)
                    row.addView(bar)
                    row.addView(textCol)
                    agendaListContainer.addView(row)
                }
            }
        }
    }

    fun renderNotes(notes: List<NoteItem>) {
        currentNotes = notes
        notesListContainer.removeAllViews()

        if (notes.isEmpty()) {
            notesListContainer.addView(createEmptyLabel(R.string.no_notes))
            return
        }

        val rowPadV = dp(context, 9)
        for (note in notes) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                setPadding(dp(context, 4), rowPadV, dp(context, 4), rowPadV)
                background = makeRippleBackground(palette.rippleColor, cornerRadiusPx = dpF(context, 8f))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                setOnClickListener { showEditNoteDialog(note) }
                setOnLongClickListener {
                    showNoteActionsDialog(note)
                    true
                }
            }

            if (note.pinned) {
                val pinDot = TextView(context).apply {
                    text = "•"
                    setTextColor(palette.accent)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    includeFontPadding = false
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        marginEnd = dp(context, 8)
                    }
                }
                row.addView(pinDot)
            }

            val bodyView = TextView(context).apply {
                text = note.body
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f,
                )
            }

            row.addView(bodyView)
            notesListContainer.addView(row)
        }
    }

    fun rebuildWidgets(host: AppWidgetHost, manager: AppWidgetManager) {
        widgetsContainer.removeAllViews()
        widgetCards.clear()

        val ids = prefs.widgetIds
        val radius = dpF(context, 10f)
        val stroke = dp(context, 1).coerceAtLeast(1)
        var renderedCount = 0

        for (id in ids) {
            val info = manager.getAppWidgetInfo(id)
            if (info == null) {
                onStaleWidgetDetected(id)
                continue
            }

            val hostView: AppWidgetHostView = try {
                host.createView(context, id, info).apply {
                    setAppWidget(id, info)
                }
            } catch (_: Exception) {
                onStaleWidgetDetected(id)
                continue
            }

            val heightDp = prefs.getWidgetHeightDp(id)
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = makeSurfaceBox(palette.surface, palette.divider, stroke, radius)
                clipToOutline = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    bottomMargin = dp(context, 12)
                }
            }

            val bar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(context, 10), 0, dp(context, 4), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(context, 30),
                )
            }

            val label = try {
                info.loadLabel(context.packageManager)
            } catch (_: Exception) {
                ""
            }
            val titleView = TextView(context).apply {
                text = label
                setTextColor(palette.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f,
                )
            }

            val menuBtn = TextView(context).apply {
                text = "⋯"
                contentDescription = context.getString(R.string.cd_widget_options)
                setTextColor(palette.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                gravity = Gravity.CENTER
                background = makeRippleBackground(palette.rippleColor, cornerRadiusPx = dpF(context, 6f))
                layoutParams = LinearLayout.LayoutParams(dp(context, 36), dp(context, 28))
                setOnClickListener {
                    showWidgetOptionsDialog(id, hostView)
                }
            }

            bar.addView(titleView)
            bar.addView(menuBtn)

            val barDivider = View(context).apply {
                setBackgroundColor(palette.divider)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(context, 1).coerceAtLeast(1),
                )
            }

            hostView.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(context, heightDp),
            )
            applyWidgetSize(hostView, heightDp)

            card.addView(bar)
            card.addView(barDivider)
            card.addView(hostView)
            widgetsContainer.addView(card)
            widgetCards.add(WidgetCardChrome(card, titleView, menuBtn, barDivider))
            renderedCount++
        }

        if (renderedCount == 0) {
            val empty = createEmptyLabel(R.string.no_widgets).apply {
                setOnClickListener { onAddWidgetRequested() }
            }
            widgetsContainer.addView(empty)
        }
    }

    private fun applyWidgetSize(hostView: AppWidgetHostView, heightDp: Int) {
        val density = context.resources.displayMetrics.density
        val widthDp = ((context.resources.displayMetrics.widthPixels / density) - 42f)
            .coerceAtLeast(160f)
        try {
            hostView.updateAppWidgetSize(
                Bundle.EMPTY,
                listOf(SizeF(widthDp, heightDp.toFloat())),
            )
        } catch (_: Exception) {
        }
    }

    private fun applyPadding() {
        rootColumn.setPadding(
            padHorizontal,
            insetTop + baseTopPad,
            padHorizontal,
            insetBottom + baseBottomPad,
        )
    }

    private fun createSectionHeader(
        titleRes: Int,
        addDescRes: Int,
        onAdd: () -> Unit,
    ): Triple<LinearLayout, TextView, TextView> {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(context, 6)
            }
        }

        val title = TextView(context).apply {
            text = context.getString(titleRes)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.08f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val addBtn = TextView(context).apply {
            text = "+"
            contentDescription = context.getString(addDescRes)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(dp(context, 40), dp(context, 36))
            setOnClickListener { onAdd() }
        }

        row.addView(title)
        row.addView(addBtn)
        return Triple(row, title, addBtn)
    }

    private fun createDivider(): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(context, 1).coerceAtLeast(1),
        ).apply {
            topMargin = dp(context, 18)
            bottomMargin = dp(context, 14)
        }
    }

    private fun createEmptyLabel(textRes: Int): TextView = TextView(context).apply {
        text = context.getString(textRes)
        setTextColor(palette.textSecondary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setPadding(dp(context, 4), dp(context, 8), dp(context, 4), dp(context, 8))
    }

    private fun toggleQuickCapture() {
        if (quickCaptureRow.visibility == VISIBLE) {
            hideQuickCapture()
        } else {
            quickCaptureRow.visibility = VISIBLE
            quickCaptureInput.requestFocus()
            onRequestIme(quickCaptureInput, true)
        }
    }

    private fun submitQuickNote() {
        val text = quickCaptureInput.text.toString().trim()
        if (text.isNotEmpty()) {
            onSaveNote(null, text)
        }
        quickCaptureInput.setText("")
        hideQuickCapture()
    }

    private fun showEditNoteDialog(note: NoteItem) {
        val input = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            maxLines = 8
            setText(note.body)
            setSelection(text.length)
        }
        val container = FrameLayout(context).apply {
            val hPad = dp(context, 20)
            val vPad = dp(context, 8)
            setPadding(hPad, vPad, hPad, vPad)
            addView(input)
        }
        val pinLabel = if (note.pinned) R.string.action_unpin else R.string.action_pin
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setTitle(R.string.note_edit_title)
            .setView(container)
            .setPositiveButton(R.string.action_save) { _, _ ->
                onSaveNote(note.id, input.text.toString())
            }
            .setNeutralButton(pinLabel) { _, _ ->
                onToggleNotePin(note.id)
            }
            .setNegativeButton(R.string.action_delete) { _, _ ->
                onDeleteNote(note.id)
            }
            .show()
    }

    private fun showNoteActionsDialog(note: NoteItem) {
        val pinLabel = context.getString(if (note.pinned) R.string.action_unpin else R.string.action_pin)
        val items = arrayOf(pinLabel, context.getString(R.string.action_delete))
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> onToggleNotePin(note.id)
                    1 -> onDeleteNote(note.id)
                }
            }
            .show()
    }

    private fun showWidgetOptionsDialog(appWidgetId: Int, hostView: AppWidgetHostView) {
        val items = arrayOf(
            context.getString(R.string.widget_resize_compact),
            context.getString(R.string.widget_resize_medium),
            context.getString(R.string.widget_resize_tall),
            context.getString(R.string.widget_remove),
        )
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> resizeWidget(appWidgetId, hostView, LauncherPrefs.WIDGET_HEIGHT_SMALL_DP)
                    1 -> resizeWidget(appWidgetId, hostView, LauncherPrefs.WIDGET_HEIGHT_MEDIUM_DP)
                    2 -> resizeWidget(appWidgetId, hostView, LauncherPrefs.WIDGET_HEIGHT_LARGE_DP)
                    3 -> onRemoveWidget(appWidgetId)
                }
            }
            .show()
    }

    private fun resizeWidget(appWidgetId: Int, hostView: AppWidgetHostView, heightDp: Int) {
        prefs.setWidgetHeightDp(appWidgetId, heightDp)
        val lp = hostView.layoutParams
        lp.height = dp(context, heightDp)
        hostView.layoutParams = lp
        applyWidgetSize(hostView, heightDp)
    }

    companion object {
        private const val MAX_AGENDA_EVENTS = 6
    }
}
