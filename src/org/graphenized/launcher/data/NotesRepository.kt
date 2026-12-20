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

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

data class NoteItem(
    val id: Long,
    val body: String,
    val pinned: Boolean,
    val updatedAt: Long,
)

class NotesRepository(context: Context) {
    private val dbHelper = NotesDbHelper(context.applicationContext)
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "NotesRepository").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var closed = false

    fun loadAll(onResult: (List<NoteItem>) -> Unit) {
        submit {
            val notes = queryAllLocked()
            postResult(notes, onResult)
        }
    }

    fun upsert(id: Long?, body: String, onResult: ((List<NoteItem>) -> Unit)? = null) {
        submit {
            val cleaned = body.trim()
            val db = dbHelper.writableDatabase
            val now = System.currentTimeMillis()

            if (cleaned.isEmpty()) {
                if (id != null) {
                    db.delete(TABLE_NOTES, "$COL_ID = ?", arrayOf(id.toString()))
                }
            } else if (id == null) {
                val values = ContentValues(3).apply {
                    put(COL_BODY, cleaned)
                    put(COL_PINNED, 0)
                    put(COL_UPDATED_AT, now)
                }
                db.insert(TABLE_NOTES, null, values)
            } else {
                val values = ContentValues(2).apply {
                    put(COL_BODY, cleaned)
                    put(COL_UPDATED_AT, now)
                }
                val rows = db.update(TABLE_NOTES, values, "$COL_ID = ?", arrayOf(id.toString()))
                if (rows == 0) {
                    values.put(COL_PINNED, 0)
                    db.insert(TABLE_NOTES, null, values)
                }
            }

            if (onResult != null) {
                postResult(queryAllLocked(), onResult)
            }
        }
    }

    fun togglePin(id: Long, onResult: ((List<NoteItem>) -> Unit)? = null) {
        submit {
            val db = dbHelper.writableDatabase
            db.execSQL(
                "UPDATE $TABLE_NOTES SET $COL_PINNED = CASE WHEN $COL_PINNED = 0 THEN 1 ELSE 0 END WHERE $COL_ID = ?",
                arrayOf<Any>(id),
            )
            if (onResult != null) {
                postResult(queryAllLocked(), onResult)
            }
        }
    }

    fun delete(id: Long, onResult: ((List<NoteItem>) -> Unit)? = null) {
        submit {
            val db = dbHelper.writableDatabase
            db.delete(TABLE_NOTES, "$COL_ID = ?", arrayOf(id.toString()))
            if (onResult != null) {
                postResult(queryAllLocked(), onResult)
            }
        }
    }

    fun close() {
        if (closed) return
        closed = true
        try {
            executor.execute {
                try {
                    dbHelper.close()
                } catch (_: Exception) {
                }
            }
            executor.shutdown()
        } catch (_: RejectedExecutionException) {
            try {
                dbHelper.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun submit(block: () -> Unit) {
        if (closed) return
        try {
            executor.execute(block)
        } catch (_: RejectedExecutionException) {
        }
    }

    private fun postResult(items: List<NoteItem>, onResult: (List<NoteItem>) -> Unit) {
        mainHandler.post {
            if (!closed) {
                onResult(items)
            }
        }
    }

    private fun queryAllLocked(): List<NoteItem> {
        val db = dbHelper.readableDatabase
        val result = ArrayList<NoteItem>()
        db.query(
            TABLE_NOTES,
            arrayOf(COL_ID, COL_BODY, COL_PINNED, COL_UPDATED_AT),
            null,
            null,
            null,
            null,
            "$COL_PINNED DESC, $COL_UPDATED_AT DESC",
        ).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(COL_ID)
            val bodyIdx = cursor.getColumnIndexOrThrow(COL_BODY)
            val pinnedIdx = cursor.getColumnIndexOrThrow(COL_PINNED)
            val updatedIdx = cursor.getColumnIndexOrThrow(COL_UPDATED_AT)
            while (cursor.moveToNext()) {
                result.add(
                    NoteItem(
                        id = cursor.getLong(idIdx),
                        body = cursor.getString(bodyIdx),
                        pinned = cursor.getInt(pinnedIdx) != 0,
                        updatedAt = cursor.getLong(updatedIdx),
                    )
                )
            }
        }
        return result
    }

    private class NotesDbHelper(context: Context) :
        SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE $TABLE_NOTES (
                    $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                    $COL_BODY TEXT NOT NULL,
                    $COL_PINNED INTEGER NOT NULL DEFAULT 0,
                    $COL_UPDATED_AT INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // Schema v1; future migrations will preserve user notes in place.
        }
    }

    companion object {
        private const val DB_NAME = "notes.db"
        private const val DB_VERSION = 1
        private const val TABLE_NOTES = "notes"
        private const val COL_ID = "_id"
        private const val COL_BODY = "body"
        private const val COL_PINNED = "pinned"
        private const val COL_UPDATED_AT = "updated_at"
    }
}
