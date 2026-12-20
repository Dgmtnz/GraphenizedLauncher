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

import java.text.Normalizer
import java.util.Locale

object AppSearchIndex {
    const val SCORE_PREFIX = 4
    const val SCORE_INITIALS = 3
    const val SCORE_WORD_START = 2
    const val SCORE_SUBSTRING = 1
    const val SCORE_NO_MATCH = 0

    fun normalize(input: String): String {
        if (input.isEmpty()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val out = StringBuilder(decomposed.length)
        for (i in 0 until decomposed.length) {
            val ch = decomposed[i]
            val type = Character.getType(ch)
            if (
                type != Character.NON_SPACING_MARK.toInt() &&
                type != Character.COMBINING_SPACING_MARK.toInt() &&
                type != Character.ENCLOSING_MARK.toInt()
            ) {
                out.append(ch)
            }
        }
        return out.toString().lowercase(Locale.ROOT).trim()
    }

    fun extractWords(normalized: String): List<String> {
        if (normalized.isEmpty()) return emptyList()
        val words = ArrayList<String>(4)
        val current = StringBuilder()
        val len = normalized.length

        for (i in 0 until len) {
            val ch = normalized[i]
            if (!ch.isLetterOrDigit()) {
                if (current.isNotEmpty()) {
                    words.add(current.toString().lowercase(Locale.ROOT))
                    current.setLength(0)
                }
                continue
            }

            if (current.isNotEmpty() && ch.isUpperCase()) {
                val prev = current[current.length - 1]
                val nextIsLower = i + 1 < len && normalized[i + 1].isLowerCase()
                if (prev.isLowerCase() || (prev.isUpperCase() && nextIsLower)) {
                    words.add(current.toString().lowercase(Locale.ROOT))
                    current.setLength(0)
                }
            }
            current.append(ch)
        }

        if (current.isNotEmpty()) {
            words.add(current.toString().lowercase(Locale.ROOT))
        }
        return words
    }

    fun buildInitials(words: List<String>): String {
        if (words.isEmpty()) return ""
        val out = StringBuilder(words.size)
        for (word in words) {
            if (word.isNotEmpty()) {
                out.append(word[0])
            }
        }
        return out.toString()
    }

    fun scoreMatch(
        normalizedLabel: String,
        words: List<String>,
        initials: String,
        normalizedQuery: String,
    ): Int {
        if (normalizedQuery.isEmpty()) return SCORE_NO_MATCH
        return when {
            normalizedLabel.startsWith(normalizedQuery) -> SCORE_PREFIX
            normalizedQuery.length >= 2 && initials.startsWith(normalizedQuery) -> SCORE_INITIALS
            words.any { it.startsWith(normalizedQuery) } -> SCORE_WORD_START
            normalizedLabel.contains(normalizedQuery) -> SCORE_SUBSTRING
            else -> SCORE_NO_MATCH
        }
    }

    fun <T> filterAndRank(
        items: List<T>,
        rawQuery: String,
        normalizedLabelOf: (T) -> String,
        wordsOf: (T) -> List<String>,
        initialsOf: (T) -> String,
    ): List<T> {
        val query = normalize(rawQuery)
        if (query.isEmpty()) {
            return items.sortedWith(compareBy(normalizedLabelOf))
        }

        val scored = ArrayList<ScoredItem<T>>(items.size.coerceAtMost(32))
        for (item in items) {
            val label = normalizedLabelOf(item)
            val score = scoreMatch(label, wordsOf(item), initialsOf(item), query)
            if (score > SCORE_NO_MATCH) {
                scored.add(ScoredItem(item, score, label))
            }
        }

        scored.sortWith(
            Comparator { a, b ->
                val byScore = b.score.compareTo(a.score)
                if (byScore != 0) byScore else a.label.compareTo(b.label)
            }
        )

        val result = ArrayList<T>(scored.size)
        for (entry in scored) {
            result.add(entry.item)
        }
        return result
    }

    private class ScoredItem<T>(
        val item: T,
        val score: Int,
        val label: String,
    )
}
