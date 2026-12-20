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
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.graphenized.launcher.R
import org.graphenized.launcher.data.AppEntry
import org.graphenized.launcher.data.AppRepository
import org.graphenized.launcher.data.AppSearchIndex
import org.graphenized.launcher.data.FavoriteSlot
import org.graphenized.launcher.data.LauncherPrefs
import org.graphenized.launcher.data.SwipeAction
import org.graphenized.launcher.system.SystemActions
import kotlin.math.abs

class DrawerView(
    context: Context,
    private val prefs: LauncherPrefs,
    private val onFavoritesChanged: () -> Unit,
    private val onSwipeLeftChanged: () -> Unit,
    private val onAppsMetadataChanged: () -> Unit,
    private val onRequestIme: (target: View?, show: Boolean) -> Unit,
) : FrameLayout(context) {

    sealed class Mode {
        data object Launch : Mode()
        data class PickFavorite(val slotIndex: Int) : Mode()
        data object PickSwipeLeftApp : Mode()
        data object HiddenApps : Mode()
    }

    var onClosed: (() -> Unit)? = null

    val isOpen: Boolean
        get() = visibility == VISIBLE

    private val contentRoot: LinearLayout
    private val searchBarRow: LinearLayout
    private val searchInput: EditText
    private val clearButton: TextView
    private val topDivider: View
    private val recyclerView: RecyclerView
    private val layoutManager: LinearLayoutManager
    private val adapter: AppListAdapter
    private val fastScrollView: FastScrollIndexView
    private val emptyView: TextView

    private val touchSlop: Int
    private val minFlingVelocity: Int
    private val maxFlingVelocity: Int
    private val dismissThresholdPx: Float

    private var palette: ThemePalette = ThemePalette.AMOLED_BLACK
    private var snapshot: AppRepository.Snapshot = AppRepository.Snapshot.EMPTY
    private var currentMode: Mode = Mode.Launch
    private var currentFiltered: List<AppEntry> = emptyList()
    private var suppressAutoLaunch = false
    private var insetTop = 0
    private var insetBottom = 0

    private var pullVelocityTracker: VelocityTracker? = null
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var dragStartY = 0f
    private var pullArmed = false
    private var pullingDown = false

    init {
        visibility = GONE
        isClickable = true
        isFocusable = true

        val config = ViewConfiguration.get(context)
        touchSlop = config.scaledTouchSlop
        minFlingVelocity = config.scaledMinimumFlingVelocity
        maxFlingVelocity = config.scaledMaximumFlingVelocity
        dismissThresholdPx = dpF(context, 72f)

        contentRoot = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        addView(contentRoot)

        searchBarRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 20), dp(context, 8), dp(context, 12), dp(context, 8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

        searchInput = EditText(context).apply {
            background = null
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setPadding(dp(context, 4), dp(context, 10), dp(context, 4), dp(context, 10))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val query = s?.toString().orEmpty()
                    clearButton.visibility = if (query.isEmpty()) GONE else VISIBLE
                    applyFilter(query, allowAutoLaunch = !suppressAutoLaunch)
                }
            })
            setOnEditorActionListener { _, actionId, _ ->
                if (
                    (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) &&
                    currentMode == Mode.Launch &&
                    currentFiltered.isNotEmpty()
                ) {
                    launchAndClose(currentFiltered[0])
                    true
                } else {
                    false
                }
            }
        }

        clearButton = TextView(context).apply {
            text = "×"
            contentDescription = context.getString(R.string.cd_clear_search)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            visibility = GONE
            layoutParams = LinearLayout.LayoutParams(dp(context, 44), dp(context, 44))
            setOnClickListener {
                searchInput.setText("")
            }
        }

        searchBarRow.addView(searchInput)
        searchBarRow.addView(clearButton)
        contentRoot.addView(searchBarRow)

        topDivider = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(context, 1).coerceAtLeast(1),
            )
        }
        contentRoot.addView(topDivider)

        val listContainer = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }

        layoutManager = LinearLayoutManager(context)
        adapter = AppListAdapter(
            context = context,
            onAppClick = ::handleAppClick,
            onAppLongClick = ::handleAppLongClick,
        )

        recyclerView = RecyclerView(context).apply {
            this.layoutManager = this@DrawerView.layoutManager
            this.adapter = this@DrawerView.adapter
            setHasFixedSize(true)
            itemAnimator = null
            clipToPadding = false
            overScrollMode = OVER_SCROLL_NEVER
            setPadding(0, dp(context, 6), dp(context, 28), dp(context, 16))
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                        onRequestIme(searchInput, false)
                    }
                }
            })
        }

        emptyView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            visibility = GONE
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }

        fastScrollView = FastScrollIndexView(context).apply {
            setPadding(0, dp(context, 12), 0, dp(context, 12))
            layoutParams = LayoutParams(
                dp(context, 26),
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.END,
            )
            onLetterSelected = { ch ->
                val pos = adapter.findPositionForLetter(ch)
                this@DrawerView.layoutManager.scrollToPositionWithOffset(pos, 0)
            }
        }

        listContainer.addView(recyclerView)
        listContainer.addView(emptyView)
        listContainer.addView(fastScrollView)
        contentRoot.addView(listContainer)
    }

    fun applyInsets(top: Int, bottom: Int) {
        insetTop = top
        insetBottom = bottom
        contentRoot.setPadding(0, insetTop, 0, insetBottom)
    }

    fun applyTheme(palette: ThemePalette) {
        this.palette = palette
        setBackgroundColor(palette.overlayBackground)
        contentRoot.setBackgroundColor(Color.TRANSPARENT)
        searchInput.setTextColor(palette.textPrimary)
        searchInput.setHintTextColor(palette.textSecondary)
        clearButton.setTextColor(palette.textSecondary)
        clearButton.background = makeRippleBackground(palette.rippleColor, cornerRadiusPx = dpF(context, 22f))
        topDivider.setBackgroundColor(palette.divider)
        emptyView.setTextColor(palette.textSecondary)
        fastScrollView.applyTheme(palette)
        adapter.applyTheme(palette, drawerTextSizeSp())
    }

    fun refreshTypography() {
        adapter.applyTheme(palette, drawerTextSizeSp())
    }

    fun updateSnapshot(snapshot: AppRepository.Snapshot) {
        this.snapshot = snapshot
        if (isOpen) {
            val prevSuppress = suppressAutoLaunch
            suppressAutoLaunch = true
            applyFilter(searchInput.text?.toString().orEmpty(), allowAutoLaunch = false)
            suppressAutoLaunch = prevSuppress
        }
    }

    fun open(mode: Mode) {
        currentMode = mode
        contentRoot.animate().cancel()
        contentRoot.translationY = 0f

        suppressAutoLaunch = true
        searchInput.setText("")
        clearButton.visibility = GONE
        searchInput.hint = when (mode) {
            Mode.Launch -> context.getString(R.string.search_apps_hint)
            is Mode.PickFavorite -> context.getString(R.string.pick_favorite_hint, mode.slotIndex + 1)
            Mode.PickSwipeLeftApp -> context.getString(R.string.pick_swipe_left_hint)
            Mode.HiddenApps -> context.getString(R.string.hidden_apps_title)
        }
        applyFilter("", allowAutoLaunch = false)
        layoutManager.scrollToPositionWithOffset(0, 0)
        visibility = VISIBLE
        suppressAutoLaunch = false

        if (mode == Mode.Launch && prefs.autoShowKeyboard) {
            searchInput.requestFocus()
            onRequestIme(searchInput, true)
        } else {
            searchInput.clearFocus()
            onRequestIme(searchInput, false)
        }
    }

    fun close() {
        if (visibility != VISIBLE) return
        onRequestIme(searchInput, false)
        searchInput.clearFocus()
        contentRoot.animate().cancel()
        contentRoot.translationY = 0f
        visibility = GONE
        onClosed?.invoke()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!isOpen) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetPullTracking()
                activePointerId = ev.getPointerId(0)
                downX = ev.x
                downY = ev.y
                pullArmed = !isTouchOnFastScroll(ev.x)
                pullingDown = false
                if (pullArmed) {
                    pullVelocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (!pullArmed) return false
                val idx = ev.findPointerIndex(activePointerId)
                if (idx < 0) return false
                pullVelocityTracker?.addMovement(ev)
                val x = ev.getX(idx)
                val y = ev.getY(idx)
                val dx = x - downX
                val dy = y - downY
                if (dy > touchSlop && dy > abs(dx) * 1.2f && !recyclerView.canScrollVertically(-1)) {
                    pullingDown = true
                    dragStartY = y
                    onRequestIme(searchInput, false)
                    return true
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                onPullSecondaryPointerUp(ev)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                resetPullTracking()
            }
        }
        return pullingDown
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!isOpen) return false

        if (pullVelocityTracker == null && pullArmed) {
            pullVelocityTracker = VelocityTracker.obtain()
        }
        pullVelocityTracker?.addMovement(ev)

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val idx = ev.findPointerIndex(activePointerId)
                if (idx < 0) return true
                val x = ev.getX(idx)
                val y = ev.getY(idx)
                if (!pullingDown) {
                    if (!pullArmed) return true
                    val dx = x - downX
                    val dy = y - downY
                    if (dy > touchSlop && dy > abs(dx) * 1.2f && !recyclerView.canScrollVertically(-1)) {
                        pullingDown = true
                        dragStartY = y
                        onRequestIme(searchInput, false)
                    } else {
                        return true
                    }
                }
                val offset = (y - dragStartY).coerceAtLeast(0f)
                contentRoot.translationY = offset
            }

            MotionEvent.ACTION_POINTER_UP -> {
                onPullSecondaryPointerUp(ev)
            }

            MotionEvent.ACTION_UP -> {
                if (!pullingDown) {
                    resetPullTracking()
                    return true
                }
                val vt = pullVelocityTracker
                vt?.computeCurrentVelocity(1000, maxFlingVelocity.toFloat())
                val vy = if (vt != null && activePointerId != MotionEvent.INVALID_POINTER_ID) {
                    vt.getYVelocity(activePointerId)
                } else {
                    0f
                }
                val shouldClose = contentRoot.translationY >= dismissThresholdPx || vy >= minFlingVelocity
                resetPullTracking()
                if (shouldClose) {
                    close()
                } else {
                    contentRoot.animate().translationY(0f).setDuration(140L).start()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                val wasPulling = pullingDown
                resetPullTracking()
                if (wasPulling) {
                    contentRoot.animate().translationY(0f).setDuration(140L).start()
                }
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        resetPullTracking()
    }

    private fun isTouchOnFastScroll(x: Float): Boolean {
        if (fastScrollView.visibility != VISIBLE) return false
        return x >= width - fastScrollView.width - dp(context, 6)
    }

    private fun onPullSecondaryPointerUp(ev: MotionEvent) {
        val pointerIndex = ev.actionIndex
        val pointerId = ev.getPointerId(pointerIndex)
        if (pointerId == activePointerId) {
            val newIndex = if (pointerIndex == 0) 1 else 0
            if (newIndex < ev.pointerCount) {
                val oldX = ev.getX(pointerIndex)
                val oldY = ev.getY(pointerIndex)
                val newX = ev.getX(newIndex)
                val newY = ev.getY(newIndex)
                downX += newX - oldX
                downY += newY - oldY
                dragStartY += newY - oldY
                activePointerId = ev.getPointerId(newIndex)
            }
        }
    }

    private fun resetPullTracking() {
        activePointerId = MotionEvent.INVALID_POINTER_ID
        pullArmed = false
        pullingDown = false
        pullVelocityTracker?.recycle()
        pullVelocityTracker = null
    }

    private fun drawerTextSizeSp(): Float = when (prefs.textSizeScale) {
        LauncherPrefs.TEXT_SIZE_SMALL -> 18f
        LauncherPrefs.TEXT_SIZE_LARGE -> 24f
        else -> 21f
    }

    private fun applyFilter(rawQuery: String, allowAutoLaunch: Boolean) {
        val source = when (currentMode) {
            Mode.HiddenApps -> snapshot.hiddenApps
            Mode.Launch, is Mode.PickFavorite, Mode.PickSwipeLeftApp -> snapshot.visibleApps
        }
        val filtered = AppSearchIndex.filterAndRank(
            items = source,
            rawQuery = rawQuery,
            normalizedLabelOf = { it.normalizedLabel },
            wordsOf = { it.words },
            initialsOf = { it.initials },
        )
        currentFiltered = filtered
        adapter.submitImmutable(filtered)

        val queryBlank = rawQuery.isBlank()
        fastScrollView.visibility = if (queryBlank && filtered.size >= FAST_SCROLL_MIN_ITEMS) {
            VISIBLE
        } else {
            GONE
        }

        if (filtered.isEmpty()) {
            emptyView.text = context.getString(
                if (currentMode == Mode.HiddenApps) R.string.no_hidden_apps else R.string.no_matching_apps,
            )
            emptyView.visibility = VISIBLE
        } else {
            emptyView.visibility = GONE
        }

        if (
            allowAutoLaunch &&
            currentMode == Mode.Launch &&
            prefs.autoLaunchSingleMatch &&
            !queryBlank &&
            filtered.size == 1
        ) {
            launchAndClose(filtered[0])
        }
    }

    private fun handleAppClick(entry: AppEntry) {
        when (val mode = currentMode) {
            Mode.Launch -> launchAndClose(entry)

            is Mode.PickFavorite -> {
                prefs.setFavorite(
                    mode.slotIndex,
                    FavoriteSlot(entry.packageName, entry.className, entry.userSerial, ""),
                )
                onFavoritesChanged()
                close()
            }

            Mode.PickSwipeLeftApp -> {
                prefs.swipeLeftAction = SwipeAction.APP
                prefs.swipeLeftAppPkg = entry.packageName
                prefs.swipeLeftAppClass = entry.className
                prefs.swipeLeftAppUser = entry.userSerial
                onSwipeLeftChanged()
                close()
            }

            Mode.HiddenApps -> {
                prefs.setHidden(entry.key, false)
                val optimistic = currentFiltered.filter { it.key != entry.key }
                currentFiltered = optimistic
                adapter.submitImmutable(optimistic)
                if (optimistic.isEmpty()) {
                    emptyView.text = context.getString(R.string.no_hidden_apps)
                    emptyView.visibility = VISIBLE
                }
                onAppsMetadataChanged()
            }
        }
    }

    private fun handleAppLongClick(entry: AppEntry) {
        if (currentMode != Mode.Launch) return
        val items = arrayOf(
            context.getString(R.string.app_menu_pin),
            context.getString(R.string.app_menu_rename),
            context.getString(R.string.app_menu_hide),
            context.getString(R.string.app_menu_info),
            context.getString(R.string.app_menu_uninstall),
        )
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setTitle(entry.displayLabel)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> pinAppToHome(entry)
                    1 -> showRenameAppDialog(entry)
                    2 -> {
                        prefs.setHidden(entry.key, true)
                        onAppsMetadataChanged()
                    }
                    3 -> {
                        SystemActions.openAppInfo(context, entry)
                        close()
                    }
                    4 -> {
                        SystemActions.requestUninstall(context, entry)
                        close()
                    }
                }
            }
            .show()
    }

    private fun pinAppToHome(entry: AppEntry) {
        val count = prefs.favoriteCount
        if (count <= 0) {
            Toast.makeText(context, R.string.pin_no_slots, Toast.LENGTH_SHORT).show()
            return
        }

        val firstEmpty = (0 until count).firstOrNull { prefs.getFavorite(it).isEmpty }
        if (firstEmpty != null) {
            prefs.setFavorite(
                firstEmpty,
                FavoriteSlot(entry.packageName, entry.className, entry.userSerial, ""),
            )
            onFavoritesChanged()
            Toast.makeText(context, R.string.pin_added, Toast.LENGTH_SHORT).show()
            return
        }

        val slotLabels = Array(count) { idx ->
            val slot = prefs.getFavorite(idx)
            if (slot.isEmpty) {
                context.getString(R.string.pin_slot_empty, idx + 1)
            } else {
                val existingLabel = slot.customLabel.ifBlank {
                    snapshot.byKey[slot.appKey]?.displayLabel
                        ?: slot.packageName.substringAfterLast('.')
                }
                context.getString(R.string.pin_slot_occupied, idx + 1, existingLabel)
            }
        }
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setTitle(R.string.pin_choose_slot_title)
            .setItems(slotLabels) { _, slotIndex ->
                prefs.setFavorite(
                    slotIndex,
                    FavoriteSlot(entry.packageName, entry.className, entry.userSerial, ""),
                )
                onFavoritesChanged()
                Toast.makeText(context, R.string.pin_added, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showRenameAppDialog(entry: AppEntry) {
        val input = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            hint = context.getString(R.string.rename_hint)
            setText(entry.displayLabel)
            setSelection(text.length)
        }
        val container = FrameLayout(context).apply {
            val hPad = dp(context, 20)
            val vPad = dp(context, 8)
            setPadding(hPad, vPad, hPad, vPad)
            addView(input)
        }
        AlertDialog.Builder(context, palette.dialogThemeRes)
            .setTitle(R.string.app_menu_rename)
            .setView(container)
            .setPositiveButton(R.string.action_save) { _, _ ->
                val cleaned = input.text.toString().trim()
                val next = if (cleaned.isEmpty() || cleaned == entry.originalLabel) null else cleaned
                prefs.setCustomLabel(entry.key, next)
                onAppsMetadataChanged()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun launchAndClose(entry: AppEntry) {
        SystemActions.launchApp(context, entry)
        close()
    }

    companion object {
        private const val FAST_SCROLL_MIN_ITEMS = 15
    }
}
