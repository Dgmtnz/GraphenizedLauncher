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

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

data class AgendaEvent(
    val eventId: Long,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val color: Int,
)

object AgendaFormatter {
    private val TIME_24H: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    private val TIME_12H: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ROOT)

    fun formatEventTime(
        event: AgendaEvent,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        is24Hour: Boolean = true,
        locale: Locale = Locale.ENGLISH,
        todayLabel: String = "Today",
        tomorrowLabel: String = "Tomorrow",
        allDayLabel: String = "All day",
    ): String {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()

        if (event.allDay) {
            // CalendarProvider stores all-day event timestamps at UTC midnight.
            val eventDate = Instant.ofEpochMilli(event.startMillis).atZone(ZoneOffset.UTC).toLocalDate()
            val dayOffset = ChronoUnit.DAYS.between(today, eventDate)
            return when {
                dayOffset <= 0L -> allDayLabel
                dayOffset == 1L -> "$tomorrowLabel · $allDayLabel"
                else -> {
                    val dayName = eventDate.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                    "$dayName · $allDayLabel"
                }
            }
        }

        val startZdt = Instant.ofEpochMilli(event.startMillis).atZone(zoneId)
        val dayOffset = ChronoUnit.DAYS.between(today, startZdt.toLocalDate())
        val timeText = startZdt.format(if (is24Hour) TIME_24H else TIME_12H)
        val dayPrefix = when (dayOffset) {
            0L -> todayLabel
            1L -> tomorrowLabel
            else -> startZdt.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
        }
        return "$dayPrefix · $timeText"
    }

    fun queryWindowMillis(
        nowMillis: Long = System.currentTimeMillis(),
        daysAhead: Long = 3L,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Pair<Long, Long> {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val windowStart = today.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val windowEnd = today.plusDays(daysAhead + 1L).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return windowStart to windowEnd
    }

    fun isEventRelevant(
        event: AgendaEvent,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (!event.allDay) {
            return event.endMillis >= nowMillis
        }
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        if (event.endMillis > event.startMillis) {
            val endUtcDate = Instant.ofEpochMilli(event.endMillis).atZone(ZoneOffset.UTC).toLocalDate()
            return endUtcDate.isAfter(today)
        }
        val startUtcDate = Instant.ofEpochMilli(event.startMillis).atZone(ZoneOffset.UTC).toLocalDate()
        return !startUtcDate.isBefore(today)
    }
}
