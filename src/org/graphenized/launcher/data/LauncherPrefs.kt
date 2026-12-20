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

package org.graphenized.launcher.data

import android.content.Context
import android.content.SharedPreferences

data class FavoriteSlot(
    val packageName: String,
    val className: String,
    val userSerial: Long,
    val customLabel: String = "",
) {
    val isEmpty: Boolean
        get() = packageName.isEmpty() || className.isEmpty()

    val appKey: String
        get() = AppEntry.makeKey(packageName, className, userSerial)

    companion object {
        val EMPTY = FavoriteSlot("", "", 0L, "")
    }
}

enum class SwipeAction {
    CAMERA,
    APP,
    RED_MOON,
    CPU_UNDERCLOCK,
    QUICK_SETTINGS,
    NONE;

    companion object {
        fun fromName(name: String?): SwipeAction =
            entries.firstOrNull { it.name == name } ?: CAMERA
    }
}

class LauncherPrefs private constructor(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var favoriteCount: Int
        get() = prefs.getInt(KEY_FAVORITE_COUNT, DEFAULT_FAVORITE_COUNT).coerceIn(0, MAX_FAVORITES)
        set(value) {
            prefs.edit().putInt(KEY_FAVORITE_COUNT, value.coerceIn(0, MAX_FAVORITES)).apply()
        }

    val favoriteSlots: List<FavoriteSlot>
        get() = List(MAX_FAVORITES) { index -> getFavorite(index) }

    fun getFavorite(index: Int): FavoriteSlot {
        if (index !in 0 until MAX_FAVORITES) return FavoriteSlot.EMPTY
        val pkg = prefs.getString(favPkgKey(index), null).orEmpty()
        val cls = prefs.getString(favClassKey(index), null).orEmpty()
        if (pkg.isEmpty() || cls.isEmpty()) return FavoriteSlot.EMPTY
        val userSerial = prefs.getLong(favUserKey(index), 0L)
        val label = prefs.getString(favLabelKey(index), null).orEmpty()
        return FavoriteSlot(pkg, cls, userSerial, label)
    }

    fun setFavorite(index: Int, slot: FavoriteSlot) {
        if (index !in 0 until MAX_FAVORITES) return
        if (slot.isEmpty) {
            clearFavorite(index)
            return
        }
        prefs.edit()
            .putString(favPkgKey(index), slot.packageName)
            .putString(favClassKey(index), slot.className)
            .putLong(favUserKey(index), slot.userSerial)
            .putString(favLabelKey(index), slot.customLabel.trim())
            .apply()
    }

    fun clearFavorite(index: Int) {
        if (index !in 0 until MAX_FAVORITES) return
        prefs.edit()
            .remove(favPkgKey(index))
            .remove(favClassKey(index))
            .remove(favUserKey(index))
            .remove(favLabelKey(index))
            .apply()
    }

    var homeAlignment: Int
        get() = prefs.getInt(KEY_HOME_ALIGNMENT, ALIGN_START).coerceIn(ALIGN_START, ALIGN_END)
        set(value) {
            prefs.edit().putInt(KEY_HOME_ALIGNMENT, value.coerceIn(ALIGN_START, ALIGN_END)).apply()
        }

    var homeVerticalAlignment: Int
        get() = prefs.getInt(KEY_HOME_VERTICAL_ALIGNMENT, VALIGN_BOTTOM)
            .coerceIn(VALIGN_TOP, VALIGN_BOTTOM)
        set(value) {
            prefs.edit()
                .putInt(KEY_HOME_VERTICAL_ALIGNMENT, value.coerceIn(VALIGN_TOP, VALIGN_BOTTOM))
                .apply()
        }

    var textSizeScale: Int
        get() = prefs.getInt(KEY_TEXT_SIZE_SCALE, TEXT_SIZE_MEDIUM)
            .coerceIn(TEXT_SIZE_SMALL, TEXT_SIZE_LARGE)
        set(value) {
            prefs.edit()
                .putInt(KEY_TEXT_SIZE_SCALE, value.coerceIn(TEXT_SIZE_SMALL, TEXT_SIZE_LARGE))
                .apply()
        }

    var themeMode: Int
        get() = prefs.getInt(KEY_THEME_MODE, THEME_AMOLED_BLACK)
            .coerceIn(THEME_AMOLED_BLACK, THEME_LIGHT)
        set(value) {
            prefs.edit()
                .putInt(KEY_THEME_MODE, value.coerceIn(THEME_AMOLED_BLACK, THEME_LIGHT))
                .apply()
        }

    var showStatusBar: Boolean
        get() = prefs.getBoolean(KEY_SHOW_STATUS_BAR, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SHOW_STATUS_BAR, value).apply()
        }

    var autoShowKeyboard: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SHOW_KEYBOARD, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_SHOW_KEYBOARD, value).apply()
        }

    var autoLaunchSingleMatch: Boolean
        get() = prefs.getBoolean(KEY_AUTO_LAUNCH_SINGLE_MATCH, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_LAUNCH_SINGLE_MATCH, value).apply()
        }

    var swipeLeftAction: SwipeAction
        get() = SwipeAction.fromName(prefs.getString(KEY_SWIPE_LEFT_ACTION, SwipeAction.CAMERA.name))
        set(value) {
            prefs.edit().putString(KEY_SWIPE_LEFT_ACTION, value.name).apply()
        }

    var swipeLeftAppPkg: String
        get() = prefs.getString(KEY_SWIPE_LEFT_APP_PKG, null).orEmpty()
        set(value) {
            prefs.edit().putString(KEY_SWIPE_LEFT_APP_PKG, value).apply()
        }

    var swipeLeftAppClass: String
        get() = prefs.getString(KEY_SWIPE_LEFT_APP_CLASS, null).orEmpty()
        set(value) {
            prefs.edit().putString(KEY_SWIPE_LEFT_APP_CLASS, value).apply()
        }

    var swipeLeftAppUser: Long
        get() = prefs.getLong(KEY_SWIPE_LEFT_APP_USER, 0L)
        set(value) {
            prefs.edit().putLong(KEY_SWIPE_LEFT_APP_USER, value).apply()
        }

    val hiddenApps: Set<String>
        get() = prefs.getStringSet(KEY_HIDDEN_APPS, null)?.toSet() ?: emptySet()

    fun isHidden(key: String): Boolean =
        prefs.getStringSet(KEY_HIDDEN_APPS, null)?.contains(key) == true

    fun setHidden(key: String, hidden: Boolean) {
        val updated = HashSet<String>(prefs.getStringSet(KEY_HIDDEN_APPS, null) ?: emptySet())
        val changed = if (hidden) updated.add(key) else updated.remove(key)
        if (changed) {
            prefs.edit().putStringSet(KEY_HIDDEN_APPS, updated).apply()
        }
    }

    val customLabels: Map<String, String>
        get() {
            val result = LinkedHashMap<String, String>()
            for ((k, v) in prefs.all) {
                if (k.startsWith(PREFIX_LABEL) && v is String && v.isNotBlank()) {
                    result[k.substring(PREFIX_LABEL.length)] = v
                }
            }
            return result
        }

    fun getCustomLabel(key: String): String? =
        prefs.getString(PREFIX_LABEL + key, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun setCustomLabel(key: String, label: String?) {
        val cleaned = label?.trim().orEmpty()
        val editor = prefs.edit()
        if (cleaned.isEmpty()) {
            editor.remove(PREFIX_LABEL + key)
        } else {
            editor.putString(PREFIX_LABEL + key, cleaned)
        }
        editor.apply()
    }

    val widgetIds: List<Int>
        get() {
            val raw = prefs.getString(KEY_WIDGET_IDS, null).orEmpty()
            if (raw.isBlank()) return emptyList()
            val out = ArrayList<Int>()
            for (token in raw.split(',')) {
                val parsed = token.trim().toIntOrNull()
                if (parsed != null && parsed >= 0 && !out.contains(parsed)) {
                    out.add(parsed)
                }
            }
            return out
        }

    fun addWidgetId(id: Int) {
        if (id < 0) return
        val current = widgetIds
        if (current.contains(id)) return
        val updated = ArrayList<Int>(current.size + 1)
        updated.addAll(current)
        updated.add(id)
        prefs.edit().putString(KEY_WIDGET_IDS, updated.joinToString(",")).apply()
    }

    fun removeWidgetId(id: Int) {
        val updated = widgetIds.filter { it != id }
        prefs.edit()
            .putString(KEY_WIDGET_IDS, updated.joinToString(","))
            .remove(widgetHeightKey(id))
            .apply()
    }

    fun getWidgetHeightDp(id: Int): Int =
        prefs.getInt(widgetHeightKey(id), DEFAULT_WIDGET_HEIGHT_DP)
            .coerceIn(MIN_WIDGET_HEIGHT_DP, MAX_WIDGET_HEIGHT_DP)

    fun setWidgetHeightDp(id: Int, dp: Int) {
        prefs.edit()
            .putInt(widgetHeightKey(id), dp.coerceIn(MIN_WIDGET_HEIGHT_DP, MAX_WIDGET_HEIGHT_DP))
            .apply()
    }

    fun registerOnChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterOnChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        private const val PREFS_NAME = "graphenized_launcher_prefs"

        const val MAX_FAVORITES = 8
        const val DEFAULT_FAVORITE_COUNT = 5

        const val ALIGN_START = 0
        const val ALIGN_CENTER = 1
        const val ALIGN_END = 2

        const val VALIGN_TOP = 0
        const val VALIGN_CENTER = 1
        const val VALIGN_BOTTOM = 2

        const val TEXT_SIZE_SMALL = 0
        const val TEXT_SIZE_MEDIUM = 1
        const val TEXT_SIZE_LARGE = 2

        const val THEME_AMOLED_BLACK = 0
        const val THEME_DARK = 1
        const val THEME_LIGHT = 2

        const val WIDGET_HEIGHT_SMALL_DP = 120
        const val WIDGET_HEIGHT_MEDIUM_DP = 180
        const val WIDGET_HEIGHT_LARGE_DP = 280
        const val DEFAULT_WIDGET_HEIGHT_DP = WIDGET_HEIGHT_MEDIUM_DP
        private const val MIN_WIDGET_HEIGHT_DP = 80
        private const val MAX_WIDGET_HEIGHT_DP = 600

        private const val KEY_FAVORITE_COUNT = "favorite_count"
        private const val KEY_HOME_ALIGNMENT = "home_alignment"
        private const val KEY_HOME_VERTICAL_ALIGNMENT = "home_vertical_alignment"
        private const val KEY_TEXT_SIZE_SCALE = "text_size_scale"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_SHOW_STATUS_BAR = "show_status_bar"
        private const val KEY_AUTO_SHOW_KEYBOARD = "auto_show_keyboard"
        private const val KEY_AUTO_LAUNCH_SINGLE_MATCH = "auto_launch_single_match"
        private const val KEY_SWIPE_LEFT_ACTION = "swipe_left_action"
        private const val KEY_SWIPE_LEFT_APP_PKG = "swipe_left_app_pkg"
        private const val KEY_SWIPE_LEFT_APP_CLASS = "swipe_left_app_class"
        private const val KEY_SWIPE_LEFT_APP_USER = "swipe_left_app_user"
        private const val KEY_HIDDEN_APPS = "hidden_apps"
        private const val KEY_WIDGET_IDS = "widget_ids"
        private const val PREFIX_LABEL = "label:"

        private fun favPkgKey(index: Int): String = "fav_${index}_pkg"
        private fun favClassKey(index: Int): String = "fav_${index}_cls"
        private fun favUserKey(index: Int): String = "fav_${index}_user"
        private fun favLabelKey(index: Int): String = "fav_${index}_label"
        private fun widgetHeightKey(id: Int): String = "widget_height_$id"

        @Volatile
        private var instance: LauncherPrefs? = null

        fun get(context: Context): LauncherPrefs =
            instance ?: synchronized(this) {
                instance ?: LauncherPrefs(context).also { instance = it }
            }
    }
}
