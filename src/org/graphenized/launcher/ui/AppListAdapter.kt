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
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import org.graphenized.launcher.R
import org.graphenized.launcher.data.AppEntry

class AppListAdapter(
    context: Context,
    private val onAppClick: (AppEntry) -> Unit,
    private val onAppLongClick: (AppEntry) -> Unit,
) : ListAdapter<AppEntry, AppListAdapter.Holder>(DIFF_CALLBACK) {

    private val workTag: String = " · " + context.getString(R.string.profile_work)
    private val privateTag: String = " · " + context.getString(R.string.profile_private)
    private val padHorizontal = dp(context, 24)
    private val padVertical = dp(context, 13)

    private var palette: ThemePalette = ThemePalette.AMOLED_BLACK
    private var textSizeSp: Float = 20f

    fun applyTheme(palette: ThemePalette, textSizeSp: Float) {
        this.palette = palette
        this.textSizeSp = textSizeSp
        notifyDataSetChanged()
    }

    fun submitImmutable(list: List<AppEntry>) {
        submitList(list.toList())
    }

    fun findPositionForLetter(ch: Char): Int {
        val list = currentList
        if (list.isEmpty()) return 0

        if (ch == '#') {
            val idx = list.indexOfFirst { entry ->
                val first = entry.normalizedLabel.firstOrNull()
                first == null || first !in 'a'..'z'
            }
            return if (idx >= 0) idx else 0
        }

        val target = ch.lowercaseChar()
        for (i in list.indices) {
            val first = list[i].normalizedLabel.firstOrNull()
            if (first != null && first >= target) {
                return i
            }
        }
        return list.size - 1
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val row = TextView(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            setPadding(padHorizontal, padVertical, padHorizontal, padVertical)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
        }
        return Holder(row)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class Holder(private val labelView: TextView) : RecyclerView.ViewHolder(labelView) {
        private var currentEntry: AppEntry? = null

        init {
            labelView.setOnClickListener {
                currentEntry?.let(onAppClick)
            }
            labelView.setOnLongClickListener {
                val entry = currentEntry ?: return@setOnLongClickListener false
                onAppLongClick(entry)
                true
            }
        }

        fun bind(entry: AppEntry) {
            currentEntry = entry
            labelView.setTextColor(palette.textPrimary)
            labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
            labelView.background = makeRippleBackground(palette.rippleColor)

            if (entry.isWorkProfile || entry.isPrivateProfile) {
                val suffix = if (entry.isPrivateProfile) privateTag else workTag
                val sb = SpannableStringBuilder(entry.displayLabel)
                val start = sb.length
                sb.append(suffix)
                sb.setSpan(
                    ForegroundColorSpan(palette.textSecondary),
                    start,
                    sb.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
                sb.setSpan(
                    RelativeSizeSpan(0.72f),
                    start,
                    sb.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
                labelView.text = sb
            } else {
                labelView.text = entry.displayLabel
            }
        }
    }

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<AppEntry>() {
            override fun areItemsTheSame(oldItem: AppEntry, newItem: AppEntry): Boolean =
                oldItem.key == newItem.key

            override fun areContentsTheSame(oldItem: AppEntry, newItem: AppEntry): Boolean =
                oldItem.displayLabel == newItem.displayLabel &&
                    oldItem.isWorkProfile == newItem.isWorkProfile &&
                    oldItem.isPrivateProfile == newItem.isPrivateProfile
        }
    }
}
