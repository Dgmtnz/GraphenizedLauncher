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

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.os.Process
import android.os.UserManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import org.graphenized.launcher.data.AppEntry

object SystemActions {
    fun goToSleep(context: Context): Boolean = PlatformBridge.goToSleep(context)

    fun expandNotifications(context: Context): Boolean = PlatformBridge.expandNotifications(context)

    fun expandQuickSettings(context: Context): Boolean = PlatformBridge.expandQuickSettings(context)

    fun isRedMoonEnabled(context: Context): Boolean = PlatformBridge.isRedMoonEnabled(context)

    fun toggleRedMoon(context: Context): Boolean = PlatformBridge.toggleRedMoon(context)

    fun isCpuUnderclockEnabled(context: Context): Boolean =
        PlatformBridge.isCpuUnderclockEnabled(context)

    fun toggleCpuUnderclock(context: Context): Boolean = PlatformBridge.toggleCpuUnderclock(context)

    fun launchApp(context: Context, entry: AppEntry, sourceBounds: Rect? = null): Boolean {
        val la = context.getSystemService(LauncherApps::class.java) ?: return false
        return try {
            la.startMainActivity(
                ComponentName(entry.packageName, entry.className),
                entry.userHandle,
                sourceBounds,
                null,
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun launchComponent(
        context: Context,
        packageName: String,
        className: String,
        userSerial: Long,
        sourceBounds: Rect? = null,
    ): Boolean {
        if (packageName.isEmpty() || className.isEmpty()) return false
        val la = context.getSystemService(LauncherApps::class.java) ?: return false
        val um = context.getSystemService(UserManager::class.java)
        val user = um?.getUserForSerialNumber(userSerial) ?: Process.myUserHandle()
        return try {
            la.startMainActivity(ComponentName(packageName, className), user, sourceBounds, null)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openClock(context: Context): Boolean {
        val alarmsIntent = Intent(AlarmClock.ACTION_SHOW_ALARMS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (startActivitySafe(context, alarmsIntent)) return true

        val timersIntent = Intent(AlarmClock.ACTION_SHOW_TIMERS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startActivitySafe(context, timersIntent)
    }

    fun openCalendar(context: Context): Boolean {
        val timeUri = CalendarContract.CONTENT_URI.buildUpon()
            .appendPath("time")
            .appendPath(System.currentTimeMillis().toString())
            .build()
        val viewIntent = Intent(Intent.ACTION_VIEW)
            .setData(timeUri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (startActivitySafe(context, viewIntent)) return true

        val selectorIntent = Intent.makeMainSelectorActivity(
            Intent.ACTION_MAIN,
            Intent.CATEGORY_APP_CALENDAR,
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startActivitySafe(context, selectorIntent)
    }

    fun openCalendarEvent(
        context: Context,
        eventId: Long,
        startMillis: Long,
        endMillis: Long,
    ): Boolean {
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        val intent = Intent(Intent.ACTION_VIEW)
            .setData(uri)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startActivitySafe(context, intent)
    }

    fun openNewCalendarEvent(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startActivitySafe(context, intent)
    }

    fun openCamera(context: Context): Boolean {
        val stillCameraIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (startActivitySafe(context, stillCameraIntent)) return true

        val captureIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startActivitySafe(context, captureIntent)
    }

    fun openAppInfo(context: Context, entry: AppEntry): Boolean {
        val la = context.getSystemService(LauncherApps::class.java)
        if (la != null) {
            try {
                la.startAppDetailsActivity(
                    ComponentName(entry.packageName, entry.className),
                    entry.userHandle,
                    null,
                    null,
                )
                return true
            } catch (_: Exception) {
            }
        }
        val fallback = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", entry.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startActivitySafe(context, fallback)
    }

    fun requestUninstall(context: Context, entry: AppEntry): Boolean {
        val intent = Intent(
            Intent.ACTION_DELETE,
            Uri.fromParts("package", entry.packageName, null),
        )
            .putExtra(Intent.EXTRA_USER, entry.userHandle)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startActivitySafe(context, intent)
    }

    private fun startActivitySafe(context: Context, intent: Intent): Boolean =
        try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
}
