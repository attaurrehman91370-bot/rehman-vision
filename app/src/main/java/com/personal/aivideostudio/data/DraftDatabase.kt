package com.personal.aivideostudio.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Lightweight offline draft journal. Large media remains in MediaStore or the
 * user's original URI; only versioned project JSON is stored in SQLite.
 */
class DraftDatabase(context: Context) : SQLiteOpenHelper(context, "vision_craft_drafts.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE drafts (project_id TEXT PRIMARY KEY NOT NULL, schema_version INTEGER NOT NULL, state_json TEXT NOT NULL, updated_at INTEGER NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Versioned JSON remains forward-compatible; future schema migrations belong here.
    }

    @Synchronized
    fun save(projectId: String, schemaVersion: Int, stateJson: String, updatedAt: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply {
            put("project_id", projectId)
            put("schema_version", schemaVersion)
            put("state_json", stateJson)
            put("updated_at", updatedAt)
        }
        writableDatabase.insertWithOnConflict("drafts", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun read(projectId: String): String? {
        readableDatabase.query(
            "drafts", arrayOf("state_json"), "project_id=?", arrayOf(projectId),
            null, null, null, "1"
        ).use { cursor -> return if (cursor.moveToFirst()) cursor.getString(0) else null }
    }
}
