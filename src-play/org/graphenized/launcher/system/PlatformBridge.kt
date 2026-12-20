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

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

object PlatformBridge {
    const val IS_ROM_BUILD = false

    fun goToSleep(context: Context): Boolean =
        LauncherAccessibilityService.instance?.lockScreen() == true

    fun expandNotifications(context: Context): Boolean =
        LauncherAccessibilityService.instance?.openNotifications() == true

    fun expandQuickSettings(context: Context): Boolean =
        LauncherAccessibilityService.instance?.openQuickSettings() == true

    fun isRedMoonEnabled(context: Context): Boolean = false

    fun toggleRedMoon(context: Context): Boolean = false

    fun isCpuUnderclockEnabled(context: Context): Boolean = false

    fun toggleCpuUnderclock(context: Context): Boolean = false

    fun isAccessibilityEnabled(context: Context): Boolean {
        if (LauncherAccessibilityService.instance != null) return true
        val am = context.getSystemService(AccessibilityManager::class.java) ?: return false
        val expectedName = LauncherAccessibilityService::class.java.name
        return try {
            am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { info ->
                    val svc = info.resolveInfo?.serviceInfo
                    svc != null &&
                        svc.packageName == context.packageName &&
                        svc.name == expectedName
                }
        } catch (_: Exception) {
            false
        }
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
    }
}
