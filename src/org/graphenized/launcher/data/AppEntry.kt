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

import android.os.UserHandle

data class AppEntry(
    val packageName: String,
    val className: String,
    val userHandle: UserHandle,
    val userSerial: Long,
    val originalLabel: String,
    val displayLabel: String,
    val normalizedLabel: String,
    val words: List<String>,
    val initials: String,
    val isWorkProfile: Boolean,
    val isPrivateProfile: Boolean,
) {
    val key: String = makeKey(packageName, className, userSerial)
    val sortKey: String = normalizedLabel

    companion object {
        fun makeKey(packageName: String, className: String, userSerial: Long): String =
            "$packageName|$className|$userSerial"
    }
}
