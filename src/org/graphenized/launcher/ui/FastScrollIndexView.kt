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
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

class FastScrollIndexView(context: Context) : View(context) {
    var onLetterSelected: ((Char) -> Unit)? = null

    private val defaultWidthPx = dp(context, 26)
    private val maxTextSizePx = sp(context, 11f)
    private var palette: ThemePalette = ThemePalette.AMOLED_BLACK
    private var activeIndex = -1

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        color = palette.textSecondary
        textSize = maxTextSizePx
    }

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        color = palette.accent
        textSize = maxTextSizePx * 1.15f
    }

    fun applyTheme(palette: ThemePalette) {
        this.palette = palette
        paint.color = palette.textSecondary
        activePaint.color = palette.accent
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = resolveSize(defaultWidthPx, widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val usableHeight = (height - paddingTop - paddingBottom).toFloat()
        if (usableHeight <= 0f) return

        val slotHeight = usableHeight / LETTERS.length
        val baseSize = minOf(maxTextSizePx, slotHeight * 0.72f).coerceAtLeast(1f)
        paint.textSize = baseSize
        activePaint.textSize = minOf(maxTextSizePx * 1.15f, slotHeight * 0.85f).coerceAtLeast(baseSize)

        val centerX = width * 0.5f
        val normalBaselineOffset = -(paint.descent() + paint.ascent()) * 0.5f
        val activeBaselineOffset = -(activePaint.descent() + activePaint.ascent()) * 0.5f

        for (i in LETTERS.indices) {
            val slotCenterY = paddingTop + slotHeight * (i + 0.5f)
            val isActive = i == activeIndex
            val p = if (isActive) activePaint else paint
            val baseline = slotCenterY + if (isActive) activeBaselineOffset else normalBaselineOffset
            canvas.drawText(LETTERS, i, i + 1, centerX, baseline, p)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val usableHeight = (height - paddingTop - paddingBottom).toFloat()
                if (usableHeight <= 0f) return true
                val relY = (event.y - paddingTop).coerceIn(0f, usableHeight - 0.01f)
                val index = ((relY / usableHeight) * LETTERS.length).toInt()
                    .coerceIn(0, LETTERS.length - 1)
                if (index != activeIndex) {
                    activeIndex = index
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onLetterSelected?.invoke(LETTERS[index])
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (activeIndex >= 0) {
                    activeIndex = -1
                    invalidate()
                }
                performClick()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (activeIndex >= 0) {
                    activeIndex = -1
                    invalidate()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    companion object {
        private const val LETTERS = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    }
}
