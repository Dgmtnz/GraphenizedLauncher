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

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

private var passedChecks = 0

private fun <T> assertEquals(expected: T, actual: T, label: String) {
    if (expected != actual) {
        throw AssertionError("FAIL [$label]: expected=<$expected> actual=<$actual>")
    }
    passedChecks++
}

private fun assertTrue(condition: Boolean, label: String) {
    if (!condition) {
        throw AssertionError("FAIL [$label]: condition was false")
    }
    passedChecks++
}

private data class FakeApp(
    val display: String,
    val normalized: String = AppSearchIndex.normalize(display),
    val words: List<String> = AppSearchIndex.extractWords(normalized),
    val initials: String = AppSearchIndex.buildInitials(words),
)

private fun testNormalize() {
    assertEquals("telefono", AppSearchIndex.normalize("Teléfono"), "normalize Spanish acute accent")
    assertEquals("camara", AppSearchIndex.normalize("Cámara"), "normalize Spanish acute a")
    assertEquals("musica", AppSearchIndex.normalize("Música"), "normalize Spanish acute u")
    assertEquals("configuracion", AppSearchIndex.normalize("Configuración"), "normalize Spanish o")
    assertEquals("uber cafe", AppSearchIndex.normalize("  Über Café  "), "normalize trim and diacritics")
    assertEquals("f-droid", AppSearchIndex.normalize("F-Droid"), "normalize keeps hyphen lowercase")
    assertEquals("", AppSearchIndex.normalize("   "), "normalize whitespace only")
}

private fun testWordsAndInitials() {
    val fdroidWords = AppSearchIndex.extractWords(AppSearchIndex.normalize("F-Droid"))
    assertEquals(listOf("f", "droid"), fdroidWords, "extractWords hyphenated")
    assertEquals("fd", AppSearchIndex.buildInitials(fdroidWords), "buildInitials F-Droid")

    val pdfWords = AppSearchIndex.extractWords(AppSearchIndex.normalize("PDF Viewer"))
    assertEquals(listOf("pdf", "viewer"), pdfWords, "extractWords multi-word")
    assertEquals("pv", AppSearchIndex.buildInitials(pdfWords), "buildInitials PDF Viewer")

    val gmsWords = AppSearchIndex.extractWords(AppSearchIndex.normalize("GmsCompat Settings"))
    assertEquals(listOf("gmscompat", "settings"), gmsWords, "extractWords normalized compound")
    assertEquals("gs", AppSearchIndex.buildInitials(gmsWords), "buildInitials GmsCompat Settings")

    assertEquals(listOf("app", "locker"), AppSearchIndex.extractWords("AppLocker"), "extractWords camelCase")
    assertEquals(listOf("pdf", "viewer"), AppSearchIndex.extractWords("PDFViewer"), "extractWords acronym camelCase")
    assertEquals(listOf("app", "2", "0"), AppSearchIndex.extractWords("app_2.0"), "extractWords punctuation and digits")
    assertEquals(emptyList<String>(), AppSearchIndex.extractWords("---"), "extractWords punctuation only")
    assertEquals("", AppSearchIndex.buildInitials(emptyList()), "buildInitials empty")
}

private fun testScoreMatchTiers() {
    val fdroid = FakeApp("F-Droid")
    val pdfViewer = FakeApp("PDF Viewer")
    val gmsCompat = FakeApp("GmsCompat Settings")
    val signal = FakeApp("Signal")

    assertEquals(
        AppSearchIndex.SCORE_PREFIX,
        AppSearchIndex.scoreMatch(signal.normalized, signal.words, signal.initials, "sig"),
        "scoreMatch prefix tier 4",
    )
    assertEquals(
        AppSearchIndex.SCORE_INITIALS,
        AppSearchIndex.scoreMatch(fdroid.normalized, fdroid.words, fdroid.initials, "fd"),
        "scoreMatch initials fd -> F-Droid",
    )
    assertEquals(
        AppSearchIndex.SCORE_INITIALS,
        AppSearchIndex.scoreMatch(pdfViewer.normalized, pdfViewer.words, pdfViewer.initials, "pv"),
        "scoreMatch initials pv -> PDF Viewer",
    )
    assertEquals(
        AppSearchIndex.SCORE_INITIALS,
        AppSearchIndex.scoreMatch(gmsCompat.normalized, gmsCompat.words, gmsCompat.initials, "gs"),
        "scoreMatch initials gs -> GmsCompat Settings",
    )
    assertEquals(
        AppSearchIndex.SCORE_WORD_START,
        AppSearchIndex.scoreMatch(pdfViewer.normalized, pdfViewer.words, pdfViewer.initials, "v"),
        "scoreMatch single char does not use initials tier",
    )
    assertEquals(
        AppSearchIndex.SCORE_WORD_START,
        AppSearchIndex.scoreMatch(gmsCompat.normalized, gmsCompat.words, gmsCompat.initials, "set"),
        "scoreMatch word-start tier 2",
    )
    assertEquals(
        AppSearchIndex.SCORE_SUBSTRING,
        AppSearchIndex.scoreMatch(fdroid.normalized, fdroid.words, fdroid.initials, "roi"),
        "scoreMatch substring tier 1",
    )
    assertEquals(
        AppSearchIndex.SCORE_NO_MATCH,
        AppSearchIndex.scoreMatch(signal.normalized, signal.words, signal.initials, "xyz"),
        "scoreMatch no match tier 0",
    )
    assertEquals(
        AppSearchIndex.SCORE_NO_MATCH,
        AppSearchIndex.scoreMatch(signal.normalized, signal.words, signal.initials, ""),
        "scoreMatch empty query tier 0",
    )
}

private fun testFilterAndRank() {
    val catalog = listOf(
        FakeApp("Presets"),
        FakeApp("GmsCompat Settings"),
        FakeApp("F-Droid"),
        FakeApp("Settings"),
        FakeApp("App Settings"),
        FakeApp("PDF Viewer"),
        FakeApp("Cámara"),
        FakeApp("Camera"),
        FakeApp("Secure File Manager"),
        FakeApp("SF Utility"),
    )

    fun search(query: String): List<String> =
        AppSearchIndex.filterAndRank(
            items = catalog,
            rawQuery = query,
            normalizedLabelOf = { it.normalized },
            wordsOf = { it.words },
            initialsOf = { it.initials },
        ).map { it.display }

    // Tier ordering for "sf": prefix ("SF Utility", 4) > initials ("Secure File Manager", 3)
    assertEquals(
        listOf("SF Utility", "Secure File Manager"),
        search("sf"),
        "filterAndRank prefix beats initials",
    )

    // Tier ordering for "set": prefix ("Settings", 4) > word-start alphabetical ("App Settings", "GmsCompat Settings", 2) > substring ("Presets", 1)
    assertEquals(
        listOf("Settings", "App Settings", "GmsCompat Settings", "Presets"),
        search("set"),
        "filterAndRank full tier order with alphabetical tie-break",
    )

    // Initials lookups ("gs" also matches substring "settin[gs]" at tier 1, ranked below tier 3)
    assertEquals(listOf("F-Droid"), search("fd"), "filterAndRank initials fd")
    assertEquals(listOf("PDF Viewer"), search("pv"), "filterAndRank initials pv")
    assertEquals(
        listOf("GmsCompat Settings", "App Settings", "Settings"),
        search("gs"),
        "filterAndRank initials gs beats substring matches in Settings",
    )

    // Diacritic-insensitive search both ways
    assertEquals(listOf("Cámara", "Camera"), search("cam"), "filterAndRank ASCII query matches accented label")
    assertEquals(listOf("Cámara", "Camera"), search("Cám"), "filterAndRank accented query matches ASCII label")

    // Empty and blank queries return all sorted alphabetically by normalized label
    val expectedAll = catalog.sortedBy { it.normalized }.map { it.display }
    assertEquals(expectedAll, search(""), "filterAndRank empty query returns sorted full catalog")
    assertEquals(expectedAll, search("   "), "filterAndRank blank query returns sorted full catalog")

    // Unmatched query
    assertEquals(emptyList<String>(), search("nonexistent"), "filterAndRank unmatched query")
}

private fun testAgendaFormatter() {
    // Reference: Friday, 2026-04-17 10:00 in America/New_York (UTC-4)
    val nyZone = ZoneId.of("America/New_York")
    val nowMillis = LocalDateTime.of(2026, 4, 17, 10, 0).atZone(nyZone).toInstant().toEpochMilli()

    val todayTimed = AgendaEvent(
        eventId = 1L,
        title = "Sync",
        startMillis = LocalDateTime.of(2026, 4, 17, 14, 30).atZone(nyZone).toInstant().toEpochMilli(),
        endMillis = LocalDateTime.of(2026, 4, 17, 15, 0).atZone(nyZone).toInstant().toEpochMilli(),
        allDay = false,
        color = 0xFF00AAFF.toInt(),
    )
    assertEquals(
        "Today · 14:30",
        AgendaFormatter.formatEventTime(todayTimed, nowMillis, nyZone, is24Hour = true, locale = Locale.ENGLISH),
        "AgendaFormatter today 24h",
    )
    assertEquals(
        "Today · 2:30 PM",
        AgendaFormatter.formatEventTime(todayTimed, nowMillis, nyZone, is24Hour = false, locale = Locale.ENGLISH),
        "AgendaFormatter today 12h",
    )

    val tomorrowTimed = AgendaEvent(
        eventId = 2L,
        title = "Dentist",
        startMillis = LocalDateTime.of(2026, 4, 18, 9, 0).atZone(nyZone).toInstant().toEpochMilli(),
        endMillis = LocalDateTime.of(2026, 4, 18, 10, 0).atZone(nyZone).toInstant().toEpochMilli(),
        allDay = false,
        color = 0,
    )
    assertEquals(
        "Tomorrow · 09:00",
        AgendaFormatter.formatEventTime(tomorrowTimed, nowMillis, nyZone, is24Hour = true, locale = Locale.ENGLISH),
        "AgendaFormatter tomorrow 24h",
    )

    // Monday, 2026-04-20 18:00 (3 days after Friday 2026-04-17)
    val mondayTimed = AgendaEvent(
        eventId = 3L,
        title = "Gym",
        startMillis = LocalDateTime.of(2026, 4, 20, 18, 0).atZone(nyZone).toInstant().toEpochMilli(),
        endMillis = LocalDateTime.of(2026, 4, 20, 19, 0).atZone(nyZone).toInstant().toEpochMilli(),
        allDay = false,
        color = 0,
    )
    assertEquals(
        "Mon · 18:00",
        AgendaFormatter.formatEventTime(mondayTimed, nowMillis, nyZone, is24Hour = true, locale = Locale.ENGLISH),
        "AgendaFormatter weekday 24h",
    )

    // All-day event stored in UTC midnight must stay on 2026-04-17 even in UTC-4 timezone
    val todayAllDay = AgendaEvent(
        eventId = 4L,
        title = "Release Day",
        startMillis = LocalDate.of(2026, 4, 17).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        endMillis = LocalDate.of(2026, 4, 18).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        allDay = true,
        color = 0,
    )
    assertEquals(
        "All day",
        AgendaFormatter.formatEventTime(todayAllDay, nowMillis, nyZone, is24Hour = true, locale = Locale.ENGLISH),
        "AgendaFormatter today all-day in negative UTC offset",
    )
    assertTrue(
        AgendaFormatter.isEventRelevant(todayAllDay, nowMillis, nyZone),
        "AgendaFormatter today all-day is relevant",
    )

    val yesterdayAllDay = AgendaEvent(
        eventId = 5L,
        title = "Old All Day",
        startMillis = LocalDate.of(2026, 4, 16).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        endMillis = LocalDate.of(2026, 4, 17).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        allDay = true,
        color = 0,
    )
    assertTrue(
        !AgendaFormatter.isEventRelevant(yesterdayAllDay, nowMillis, nyZone),
        "AgendaFormatter yesterday all-day excluded in negative UTC offset",
    )

    val tomorrowAllDay = AgendaEvent(
        eventId = 6L,
        title = "Weekend Trip",
        startMillis = LocalDate.of(2026, 4, 18).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        endMillis = LocalDate.of(2026, 4, 19).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        allDay = true,
        color = 0,
    )
    assertEquals(
        "Tomorrow · All day",
        AgendaFormatter.formatEventTime(tomorrowAllDay, nowMillis, nyZone, is24Hour = true, locale = Locale.ENGLISH),
        "AgendaFormatter tomorrow all-day",
    )

    val mondayAllDay = AgendaEvent(
        eventId = 7L,
        title = "Conference",
        startMillis = LocalDate.of(2026, 4, 20).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        endMillis = LocalDate.of(2026, 4, 21).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        allDay = true,
        color = 0,
    )
    assertEquals(
        "Mon · All day",
        AgendaFormatter.formatEventTime(mondayAllDay, nowMillis, nyZone, is24Hour = true, locale = Locale.ENGLISH),
        "AgendaFormatter weekday all-day",
    )

    val pastTimed = AgendaEvent(
        eventId = 8L,
        title = "Morning Standup",
        startMillis = LocalDateTime.of(2026, 4, 17, 8, 30).atZone(nyZone).toInstant().toEpochMilli(),
        endMillis = LocalDateTime.of(2026, 4, 17, 9, 0).atZone(nyZone).toInstant().toEpochMilli(),
        allDay = false,
        color = 0,
    )
    assertTrue(
        !AgendaFormatter.isEventRelevant(pastTimed, nowMillis, nyZone),
        "AgendaFormatter ended timed event excluded",
    )

    val (winStart, winEnd) = AgendaFormatter.queryWindowMillis(nowMillis, daysAhead = 3L, zoneId = nyZone)
    assertEquals(
        LocalDate.of(2026, 4, 17).atStartOfDay(nyZone).toInstant().toEpochMilli(),
        winStart,
        "AgendaFormatter queryWindow start of today",
    )
    assertEquals(
        LocalDate.of(2026, 4, 21).atStartOfDay(nyZone).toInstant().toEpochMilli(),
        winEnd,
        "AgendaFormatter queryWindow end after +3 days",
    )
}

fun main() {
    testNormalize()
    testWordsAndInitials()
    testScoreMatchTiers()
    testFilterAndRank()
    testAgendaFormatter()
    println("PASS: $passedChecks checks passed")
}
