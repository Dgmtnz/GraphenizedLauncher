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
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import org.graphenized.launcher.data.LauncherPrefs
import kotlin.math.roundToInt

data class ThemePalette(
    val background: Int,
    val surface: Int,
    val divider: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val isLight: Boolean,
    val showWallpaper: Boolean,
) {
    val overlayBackground: Int
        get() = if (showWallpaper) 0xF009090B.toInt() else background

    val rippleColor: Int
        get() = if (isLight) 0x1F000000 else 0x24FFFFFF

    val dialogThemeRes: Int
        get() = if (isLight) {
            android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        } else {
            android.R.style.Theme_DeviceDefault_Dialog_Alert
        }

    companion object {
        val AMOLED_BLACK = ThemePalette(
            background = 0xFF000000.toInt(),
            surface = 0xFF111113.toInt(),
            divider = 0xFF262629.toInt(),
            textPrimary = 0xFFF2F2F2.toInt(),
            textSecondary = 0xFF8E8E93.toInt(),
            accent = 0xFFFFFFFF.toInt(),
            isLight = false,
            showWallpaper = false,
        )

        val DARK = ThemePalette(
            background = 0xB809090B.toInt(),
            surface = 0xE6141418.toInt(),
            divider = 0xFF2C2C32.toInt(),
            textPrimary = 0xFFF5F5F7.toInt(),
            textSecondary = 0xFFA1A1AA.toInt(),
            accent = 0xFFFFFFFF.toInt(),
            isLight = false,
            showWallpaper = true,
        )

        val LIGHT = ThemePalette(
            background = 0xFFF7F7F5.toInt(),
            surface = 0xFFEBEBE6.toInt(),
            divider = 0xFFD4D4CE.toInt(),
            textPrimary = 0xFF111111.toInt(),
            textSecondary = 0xFF5F5F5F.toInt(),
            accent = 0xFF000000.toInt(),
            isLight = true,
            showWallpaper = false,
        )

        fun forMode(mode: Int): ThemePalette = when (mode) {
            LauncherPrefs.THEME_DARK -> DARK
            LauncherPrefs.THEME_LIGHT -> LIGHT
            else -> AMOLED_BLACK
        }
    }
}

internal fun dp(context: Context, value: Int): Int =
    (value * context.resources.displayMetrics.density).roundToInt()

internal fun dpF(context: Context, value: Float): Float =
    value * context.resources.displayMetrics.density

internal fun sp(context: Context, value: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, context.resources.displayMetrics)

internal fun textSizeSpForScale(scale: Int): Float = when (scale) {
    LauncherPrefs.TEXT_SIZE_SMALL -> 20f
    LauncherPrefs.TEXT_SIZE_LARGE -> 28f
    else -> 24f
}

internal fun makeRippleBackground(
    rippleColor: Int,
    fillColor: Int = Color.TRANSPARENT,
    cornerRadiusPx: Float = 0f,
    strokeColor: Int = Color.TRANSPARENT,
    strokeWidthPx: Int = 0,
): Drawable {
    val content: Drawable? = if (fillColor != Color.TRANSPARENT || strokeWidthPx > 0) {
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = cornerRadiusPx
            if (strokeWidthPx > 0) {
                setStroke(strokeWidthPx, strokeColor)
            }
        }
    } else {
        null
    }
    val mask: Drawable = if (cornerRadiusPx > 0f) {
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.WHITE)
            cornerRadius = cornerRadiusPx
        }
    } else {
        ColorDrawable(Color.WHITE)
    }
    return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
}

internal fun makeSurfaceBox(
    fillColor: Int,
    strokeColor: Int,
    strokeWidthPx: Int,
    cornerRadiusPx: Float,
): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    setColor(fillColor)
    cornerRadius = cornerRadiusPx
    if (strokeWidthPx > 0) {
        setStroke(strokeWidthPx, strokeColor)
    }
}
