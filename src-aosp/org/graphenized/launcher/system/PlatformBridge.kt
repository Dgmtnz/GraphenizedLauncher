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

package org.graphenized.launcher.system

import android.app.StatusBarManager
import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings

object PlatformBridge {
    const val IS_ROM_BUILD = true

    private const val SETTING_RED_MOON = "red_moon_activated"
    private const val SETTING_CPU_UNDERCLOCK = "cpu_underclock_enabled"

    fun goToSleep(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java) ?: return false
        return try {
            pm.goToSleep(SystemClock.uptimeMillis())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun expandNotifications(context: Context): Boolean {
        val sbm = context.getSystemService(StatusBarManager::class.java) ?: return false
        return try {
            sbm.expandNotificationsPanel()
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun expandQuickSettings(context: Context): Boolean {
        val sbm = context.getSystemService(StatusBarManager::class.java) ?: return false
        return try {
            sbm.expandSettingsPanel()
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun isRedMoonEnabled(context: Context): Boolean =
        Settings.Secure.getInt(context.contentResolver, SETTING_RED_MOON, 0) != 0

    fun toggleRedMoon(context: Context): Boolean {
        val current = isRedMoonEnabled(context)
        val next = !current
        return try {
            Settings.Secure.putInt(context.contentResolver, SETTING_RED_MOON, if (next) 1 else 0)
            next
        } catch (_: SecurityException) {
            current
        }
    }

    fun isCpuUnderclockEnabled(context: Context): Boolean =
        Settings.Global.getInt(context.contentResolver, SETTING_CPU_UNDERCLOCK, 0) != 0

    fun toggleCpuUnderclock(context: Context): Boolean {
        val current = isCpuUnderclockEnabled(context)
        val next = !current
        return try {
            Settings.Global.putInt(
                context.contentResolver,
                SETTING_CPU_UNDERCLOCK,
                if (next) 1 else 0,
            )
            next
        } catch (_: SecurityException) {
            current
        }
    }

    fun isAccessibilityEnabled(context: Context): Boolean = true

    fun openAccessibilitySettings(context: Context) = Unit
}
