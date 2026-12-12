package com.benny882007.mptagrenamer

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import com.benny882007.mptagrenamer.core.storage.Mp3Document
import java.util.UUID

data class SafDocumentIndex(
    val sessionId: String,
    val treeUri: Uri,
    val documentCount: Int
)

/**
 * Disk-backed, ordered index of MP3 document URIs discovered through one SAF tree.
 *
 * A new session is invisible to readers until [complete] succeeds. This lets a
 * cancelled or failed traversal leave the last complete index usable.
 * Only document identity/display metadata is stored; file descriptors and parsed
 * audio metadata are deliberately not persisted here.
 */
class SafDocumentIndexStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_SESSIONS (
                $COLUMN_SESSION_ID TEXT PRIMARY KEY NOT NULL,
                $COLUMN_TREE_URI TEXT NOT NULL,
                $COLUMN_COMPLETE INTEGER NOT NULL DEFAULT 0,
                $COLUMN_CREATED_AT INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_DOCUMENTS (
                $COLUMN_SESSION_ID TEXT NOT NULL,
                $COLUMN_ORDINAL INTEGER NOT NULL,
                $COLUMN_DOCUMENT_URI TEXT NOT NULL,
                $COLUMN_DISPLAY_NAME TEXT NOT NULL,
                $COLUMN_CAN_RENAME INTEGER NOT NULL,
                PRIMARY KEY ($COLUMN_SESSION_ID, $COLUMN_ORDINAL),
                FOREIGN KEY ($COLUMN_SESSION_ID) REFERENCES $TABLE_SESSIONS($COLUMN_SESSION_ID)
                    ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX index_documents_session_ordinal ON $TABLE_DOCUMENTS($COLUMN_SESSION_ID, $COLUMN_ORDINAL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw IllegalStateException("No migration path from database version $oldVersion to $newVersion")
    }

    /** Removes abandoned, unpublished scans. Complete indexes are retained. */
    fun discardIncompleteSessions() {
        writableDatabase.delete(TABLE_SESSIONS, "$COLUMN_COMPLETE = 0", null)
    }

    fun begin(treeUri: Uri): String {
        val sessionId = UUID.randomUUID().toString()
        val values = ContentValues().apply {
            put(COLUMN_SESSION_ID, sessionId)
            put(COLUMN_TREE_URI, treeUri.toString())
            put(COLUMN_COMPLETE, 0)
            put(COLUMN_CREATED_AT, System.currentTimeMillis())
        }
        writableDatabase.insertOrThrow(TABLE_SESSIONS, null, values)
        return sessionId
    }

    fun append(sessionId: String, ordinal: Int, document: Mp3Document) {
        require(ordinal >= 0) { "Document ordinal must not be negative" }
        val values = ContentValues().apply {
            put(COLUMN_SESSION_ID, sessionId)
            put(COLUMN_ORDINAL, ordinal)
            put(COLUMN_DOCUMENT_URI, document.uri.toString())
            put(COLUMN_DISPLAY_NAME, document.displayName)
            put(COLUMN_CAN_RENAME, if (document.canRename) 1 else 0)
        }
        writableDatabase.insertOrThrow(TABLE_DOCUMENTS, null, values)
    }

    /** Atomically publishes this index and removes older sessions. */
    fun complete(sessionId: String): SafDocumentIndex? {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues().apply { put(COLUMN_COMPLETE, 1) }
            val updated = db.update(
                TABLE_SESSIONS,
                values,
                "$COLUMN_SESSION_ID = ?",
                arrayOf(sessionId)
            )
            if (updated != 1) return null

            val index = queryIndex(db, sessionId) ?: return null
            db.delete(TABLE_SESSIONS, "$COLUMN_SESSION_ID != ?", arrayOf(sessionId))
            db.setTransactionSuccessful()
            return index
        } finally {
            db.endTransaction()
        }
    }

    fun discard(sessionId: String) {
        writableDatabase.delete(TABLE_SESSIONS, "$COLUMN_SESSION_ID = ?", arrayOf(sessionId))
    }

    fun active(treeUri: Uri): SafDocumentIndex? {
        val db = readableDatabase
        db.query(
            TABLE_SESSIONS,
            arrayOf(COLUMN_SESSION_ID),
            "$COLUMN_TREE_URI = ? AND $COLUMN_COMPLETE = 1",
            arrayOf(treeUri.toString()),
            null,
            null,
            "$COLUMN_CREATED_AT DESC",
            "1"
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            return queryIndex(db, cursor.getString(0))
        }
    }

    fun page(sessionId: String, offset: Int, limit: Int): List<Mp3Document> {
        require(offset >= 0) { "Page offset must not be negative" }
        require(limit > 0) { "Page size must be positive" }
        val result = ArrayList<Mp3Document>(limit)
        readableDatabase.query(
            TABLE_DOCUMENTS,
            arrayOf(COLUMN_DOCUMENT_URI, COLUMN_DISPLAY_NAME, COLUMN_CAN_RENAME),
            "$COLUMN_SESSION_ID = ?",
            arrayOf(sessionId),
            null,
            null,
            "$COLUMN_ORDINAL ASC",
            "$offset, $limit"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += Mp3Document(
                    uri = Uri.parse(cursor.getString(0)),
                    displayName = cursor.getString(1),
                    canRename = cursor.getInt(2) != 0
                )
            }
        }
        return result
    }

    private fun queryIndex(db: SQLiteDatabase, sessionId: String): SafDocumentIndex? {
        db.query(
            TABLE_SESSIONS,
            arrayOf(COLUMN_TREE_URI, COLUMN_COMPLETE),
            "$COLUMN_SESSION_ID = ?",
            arrayOf(sessionId),
            null,
            null,
            null
        ).use { cursor ->
            if (!cursor.moveToFirst() || cursor.getInt(1) != 1) return null
            val count = db.rawQuery(
                "SELECT COUNT(*) FROM $TABLE_DOCUMENTS WHERE $COLUMN_SESSION_ID = ?",
                arrayOf(sessionId)
            ).use { countCursor ->
                if (countCursor.moveToFirst()) countCursor.getInt(0) else 0
            }
            return SafDocumentIndex(sessionId, Uri.parse(cursor.getString(0)), count)
        }
    }

    private companion object {
        const val DATABASE_NAME = "saf_document_index.db"
        const val DATABASE_VERSION = 1
        const val TABLE_SESSIONS = "index_sessions"
        const val TABLE_DOCUMENTS = "indexed_documents"
        const val COLUMN_SESSION_ID = "session_id"
        const val COLUMN_TREE_URI = "tree_uri"
        const val COLUMN_COMPLETE = "is_complete"
        const val COLUMN_CREATED_AT = "created_at"
        const val COLUMN_ORDINAL = "ordinal"
        const val COLUMN_DOCUMENT_URI = "document_uri"
        const val COLUMN_DISPLAY_NAME = "display_name"
        const val COLUMN_CAN_RENAME = "can_rename"
    }
}
