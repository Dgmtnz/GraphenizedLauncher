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

import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.roundToInt

class HorizontalPagerView(context: Context) : ViewGroup(context) {
    var currentPage: Int = PAGE_HOME
        private set

    var onPageChanged: ((Int) -> Unit)? = null
    var onSwipeLeftFromHome: (() -> Unit)? = null
    var onSwipeUpFromHome: (() -> Unit)? = null
    var onSwipeDownFromHome: (() -> Unit)? = null
    var onTwoFingerSwipeDown: (() -> Unit)? = null

    private val scroller = OverScroller(context, DecelerateInterpolator(1.6f))
    private val touchSlop: Int
    private val minFlingVelocity: Int
    private val maxFlingVelocity: Int
    private val swipeThresholdPx: Float

    private var velocityTracker: VelocityTracker? = null
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var maxPointers = 1
    private var dragMode = MODE_NONE
    private var gestureHandled = false

    init {
        val config = ViewConfiguration.get(context)
        touchSlop = config.scaledTouchSlop
        minFlingVelocity = config.scaledMinimumFlingVelocity
        maxFlingVelocity = config.scaledMaximumFlingVelocity
        swipeThresholdPx = dpF(context, 48f)
    }

    fun snapToPage(page: Int, animate: Boolean = true) {
        val target = page.coerceIn(PAGE_PRODUCTIVITY, PAGE_HOME)
        val changed = target != currentPage
        currentPage = target
        val targetX = target * width

        if (width <= 0 || !animate) {
            scroller.abortAnimation()
            if (scrollX != targetX) {
                scrollTo(targetX, 0)
            }
        } else {
            val dx = targetX - scrollX
            if (dx != 0) {
                val fraction = (abs(dx).toFloat() / width.coerceAtLeast(1)).coerceIn(0.15f, 1f)
                val duration = (180 + (120 * fraction)).roundToInt()
                scroller.abortAnimation()
                scroller.startScroll(scrollX, 0, dx, 0, duration)
                postInvalidateOnAnimation()
            }
        }

        if (changed) {
            onPageChanged?.invoke(target)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)

        val childWidthSpec = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val childHeightSpec = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) {
            getChildAt(i).measure(childWidthSpec, childHeightSpec)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        for (i in 0 until childCount) {
            val left = i * w
            getChildAt(i).layout(left, 0, left + w, h)
        }
        if (dragMode != MODE_HORIZONTAL_PAGE && (changed || scroller.isFinished)) {
            if (changed) {
                scroller.abortAnimation()
            }
            val expectedX = currentPage * w
            if (scrollX != expectedX) {
                scrollTo(expectedX, 0)
            }
        }
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, 0)
            postInvalidateOnAnimation()
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            endDragAndReset()
            return false
        }

        if (action != MotionEvent.ACTION_DOWN && dragMode != MODE_NONE) {
            return true
        }

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                resetTracking(ev)
                if (!scroller.isFinished) {
                    scroller.abortAnimation()
                    if (scrollX != currentPage * width) {
                        dragMode = MODE_HORIZONTAL_PAGE
                        return true
                    }
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                maxPointers = maxOf(maxPointers, ev.pointerCount)
                velocityTracker?.addMovement(ev)
            }

            MotionEvent.ACTION_MOVE -> {
                maxPointers = maxOf(maxPointers, ev.pointerCount)
                val idx = ev.findPointerIndex(activePointerId)
                if (idx < 0) return false
                velocityTracker?.addMovement(ev)
                val x = ev.getX(idx)
                val y = ev.getY(idx)
                if (detectDragMode(x, y)) {
                    return true
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                onSecondaryPointerUp(ev)
            }
        }

        return dragMode != MODE_NONE
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (velocityTracker == null) {
            velocityTracker = VelocityTracker.obtain()
        }
        velocityTracker?.addMovement(ev)

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!scroller.isFinished) {
                    scroller.abortAnimation()
                }
                resetTracking(ev)
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                maxPointers = maxOf(maxPointers, ev.pointerCount)
            }

            MotionEvent.ACTION_MOVE -> {
                maxPointers = maxOf(maxPointers, ev.pointerCount)
                val idx = ev.findPointerIndex(activePointerId)
                if (idx < 0) return true
                val x = ev.getX(idx)
                val y = ev.getY(idx)

                if (dragMode == MODE_NONE) {
                    detectDragMode(x, y)
                }

                if (dragMode == MODE_HORIZONTAL_PAGE) {
                    val deltaX = lastX - x
                    val nextX = (scrollX + deltaX).roundToInt().coerceIn(0, width)
                    scrollTo(nextX, 0)
                    lastX = x
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                onSecondaryPointerUp(ev)
            }

            MotionEvent.ACTION_UP -> {
                val idx = ev.findPointerIndex(activePointerId)
                val x = if (idx >= 0) ev.getX(idx) else lastX
                val y = if (idx >= 0) ev.getY(idx) else downY
                finishGesture(x, y)
                endDragAndReset()
            }

            MotionEvent.ACTION_CANCEL -> {
                if (dragMode == MODE_HORIZONTAL_PAGE) {
                    snapToPage(currentPage, animate = true)
                }
                endDragAndReset()
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        recycleVelocityTracker()
    }

    private fun resetTracking(ev: MotionEvent) {
        recycleVelocityTracker()
        velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
        activePointerId = ev.getPointerId(0)
        downX = ev.x
        downY = ev.y
        lastX = ev.x
        maxPointers = ev.pointerCount.coerceAtLeast(1)
        dragMode = MODE_NONE
        gestureHandled = false
    }

    private fun detectDragMode(x: Float, y: Float): Boolean {
        val totalDx = x - downX
        val totalDy = y - downY
        val absDx = abs(totalDx)
        val absDy = abs(totalDy)

        if (currentPage == PAGE_HOME) {
            if (absDx > touchSlop && absDx > absDy) {
                if (totalDx > 0f) {
                    dragMode = MODE_HORIZONTAL_PAGE
                    lastX = x
                    return true
                } else {
                    dragMode = MODE_HOME_GESTURE
                    lastX = x
                    return true
                }
            }
            if (absDy > touchSlop && absDy > absDx) {
                dragMode = MODE_HOME_GESTURE
                lastX = x
                return true
            }
            return false
        }

        // Page 0 (Productivity): pass vertical scrolling untouched, capture horizontal left drag.
        if (totalDx < -touchSlop && absDx > absDy * 1.15f) {
            val productivityChild = if (childCount > 0) getChildAt(PAGE_PRODUCTIVITY) else null
            if (!canChildScrollHorizontally(productivityChild, false, totalDx.toInt(), x.toInt(), y.toInt())) {
                dragMode = MODE_HORIZONTAL_PAGE
                lastX = x
                return true
            }
        }
        return false
    }

    private fun finishGesture(upX: Float, upY: Float) {
        val vt = velocityTracker
        vt?.computeCurrentVelocity(1000, maxFlingVelocity.toFloat())
        val vx = if (vt != null && activePointerId != MotionEvent.INVALID_POINTER_ID) {
            vt.getXVelocity(activePointerId)
        } else {
            0f
        }
        val vy = if (vt != null && activePointerId != MotionEvent.INVALID_POINTER_ID) {
            vt.getYVelocity(activePointerId)
        } else {
            0f
        }

        if (dragMode == MODE_HORIZONTAL_PAGE) {
            val target = when {
                vx > minFlingVelocity -> PAGE_PRODUCTIVITY
                vx < -minFlingVelocity -> PAGE_HOME
                scrollX < width / 2 -> PAGE_PRODUCTIVITY
                else -> PAGE_HOME
            }
            snapToPage(target, animate = true)
            return
        }

        if (dragMode == MODE_HOME_GESTURE && !gestureHandled && currentPage == PAGE_HOME) {
            val totalDx = upX - downX
            val totalDy = upY - downY
            val absDx = abs(totalDx)
            val absDy = abs(totalDy)

            if (absDx > absDy) {
                if (totalDx < -swipeThresholdPx || (totalDx < -touchSlop && vx < -minFlingVelocity)) {
                    gestureHandled = true
                    onSwipeLeftFromHome?.invoke()
                }
            } else {
                if (totalDy < -swipeThresholdPx || (totalDy < -touchSlop && vy < -minFlingVelocity)) {
                    gestureHandled = true
                    onSwipeUpFromHome?.invoke()
                } else if (totalDy > swipeThresholdPx || (totalDy > touchSlop && vy > minFlingVelocity)) {
                    gestureHandled = true
                    if (maxPointers >= 2) {
                        onTwoFingerSwipeDown?.invoke()
                    } else {
                        onSwipeDownFromHome?.invoke()
                    }
                }
            }
        }
    }

    private fun onSecondaryPointerUp(ev: MotionEvent) {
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
                lastX = newX
                activePointerId = ev.getPointerId(newIndex)
            }
        }
    }

    private fun endDragAndReset() {
        dragMode = MODE_NONE
        activePointerId = MotionEvent.INVALID_POINTER_ID
        maxPointers = 1
        gestureHandled = false
        recycleVelocityTracker()
    }

    private fun recycleVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private fun canChildScrollHorizontally(
        view: View?,
        checkSelf: Boolean,
        dx: Int,
        x: Int,
        y: Int,
    ): Boolean {
        if (view == null || view.visibility != VISIBLE) return false
        if (view is ViewGroup) {
            val sx = view.scrollX
            val sy = view.scrollY
            for (i in view.childCount - 1 downTo 0) {
                val child = view.getChildAt(i)
                val childLeft = child.left
                val childTop = child.top
                if (
                    x + sx >= childLeft &&
                    x + sx < child.right &&
                    y + sy >= childTop &&
                    y + sy < child.bottom &&
                    canChildScrollHorizontally(
                        child,
                        true,
                        dx,
                        x + sx - childLeft,
                        y + sy - childTop,
                    )
                ) {
                    return true
                }
            }
        }
        return checkSelf && view.canScrollHorizontally(-dx)
    }

    companion object {
        const val PAGE_PRODUCTIVITY = 0
        const val PAGE_HOME = 1

        private const val MODE_NONE = 0
        private const val MODE_HORIZONTAL_PAGE = 1
        private const val MODE_HOME_GESTURE = 2
    }
}
