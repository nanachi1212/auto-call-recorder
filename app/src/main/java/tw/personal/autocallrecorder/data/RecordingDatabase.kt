package tw.personal.autocallrecorder.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class RecordingDatabase(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_RECORDINGS (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_FILE_NAME TEXT NOT NULL,
                $COL_CONTENT_URI TEXT NOT NULL,
                $COL_LOCAL_PATH TEXT NOT NULL,
                $COL_CALL_TYPE TEXT NOT NULL,
                $COL_DIRECTION TEXT NOT NULL,
                $COL_CONTACT_NAME TEXT NOT NULL,
                $COL_PHONE_NUMBER TEXT NOT NULL,
                $COL_STARTED_AT INTEGER NOT NULL,
                $COL_DURATION_MS INTEGER NOT NULL,
                $COL_FILE_SIZE INTEGER NOT NULL,
                $COL_AUDIO_SOURCE TEXT NOT NULL,
                $COL_STARRED INTEGER NOT NULL DEFAULT 0,
                $COL_NOTE TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX idx_recordings_started ON $TABLE_RECORDINGS($COL_STARTED_AT DESC)",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema v1 initial release
    }

    fun insert(entity: RecordingEntity): Long {
        val values = ContentValues().apply {
            put(COL_FILE_NAME, entity.fileName)
            put(COL_CONTENT_URI, entity.contentUri)
            put(COL_LOCAL_PATH, entity.localFilePath)
            put(COL_CALL_TYPE, entity.callType.name)
            put(COL_DIRECTION, entity.direction.name)
            put(COL_CONTACT_NAME, entity.contactName)
            put(COL_PHONE_NUMBER, entity.phoneNumber)
            put(COL_STARTED_AT, entity.startedAtMillis)
            put(COL_DURATION_MS, entity.durationMs)
            put(COL_FILE_SIZE, entity.fileSizeBytes)
            put(COL_AUDIO_SOURCE, entity.audioSourceLabel)
            put(COL_STARRED, if (entity.starred) 1 else 0)
            put(COL_NOTE, entity.note)
        }
        return writableDatabase.insert(TABLE_RECORDINGS, null, values)
    }

    fun queryAll(): List<RecordingEntity> {
        val result = mutableListOf<RecordingEntity>()
        readableDatabase.query(
            TABLE_RECORDINGS,
            null,
            null,
            null,
            null,
            null,
            "$COL_STARTED_AT DESC",
        ).use { cursor ->
            val idxId = cursor.getColumnIndexOrThrow(COL_ID)
            val idxFileName = cursor.getColumnIndexOrThrow(COL_FILE_NAME)
            val idxContentUri = cursor.getColumnIndexOrThrow(COL_CONTENT_URI)
            val idxLocalPath = cursor.getColumnIndexOrThrow(COL_LOCAL_PATH)
            val idxCallType = cursor.getColumnIndexOrThrow(COL_CALL_TYPE)
            val idxDirection = cursor.getColumnIndexOrThrow(COL_DIRECTION)
            val idxContactName = cursor.getColumnIndexOrThrow(COL_CONTACT_NAME)
            val idxPhoneNumber = cursor.getColumnIndexOrThrow(COL_PHONE_NUMBER)
            val idxStartedAt = cursor.getColumnIndexOrThrow(COL_STARTED_AT)
            val idxDuration = cursor.getColumnIndexOrThrow(COL_DURATION_MS)
            val idxSize = cursor.getColumnIndexOrThrow(COL_FILE_SIZE)
            val idxSource = cursor.getColumnIndexOrThrow(COL_AUDIO_SOURCE)
            val idxStarred = cursor.getColumnIndexOrThrow(COL_STARRED)
            val idxNote = cursor.getColumnIndexOrThrow(COL_NOTE)

            while (cursor.moveToNext()) {
                result += RecordingEntity(
                    id = cursor.getLong(idxId),
                    fileName = cursor.getString(idxFileName),
                    contentUri = cursor.getString(idxContentUri),
                    localFilePath = cursor.getString(idxLocalPath),
                    callType = parseEnum(cursor.getString(idxCallType), CallType.CELLULAR),
                    direction = parseEnum(cursor.getString(idxDirection), CallDirection.UNKNOWN),
                    contactName = cursor.getString(idxContactName),
                    phoneNumber = cursor.getString(idxPhoneNumber),
                    startedAtMillis = cursor.getLong(idxStartedAt),
                    durationMs = cursor.getLong(idxDuration),
                    fileSizeBytes = cursor.getLong(idxSize),
                    audioSourceLabel = cursor.getString(idxSource),
                    starred = cursor.getInt(idxStarred) == 1,
                    note = cursor.getString(idxNote),
                )
            }
        }
        return result
    }

    fun updateStar(id: Long, starred: Boolean) {
        val values = ContentValues().apply { put(COL_STARRED, if (starred) 1 else 0) }
        writableDatabase.update(TABLE_RECORDINGS, values, "$COL_ID = ?", arrayOf(id.toString()))
    }

    fun updateContactAndNote(id: Long, contactName: String, phoneNumber: String, note: String) {
        val values = ContentValues().apply {
            put(COL_CONTACT_NAME, contactName)
            put(COL_PHONE_NUMBER, phoneNumber)
            put(COL_NOTE, note)
        }
        writableDatabase.update(TABLE_RECORDINGS, values, "$COL_ID = ?", arrayOf(id.toString()))
    }

    fun deleteById(id: Long) {
        writableDatabase.delete(TABLE_RECORDINGS, "$COL_ID = ?", arrayOf(id.toString()))
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    private companion object {
        const val DB_NAME = "auto_call_recorder.db"
        const val DB_VERSION = 1
        const val TABLE_RECORDINGS = "recordings"
        const val COL_ID = "id"
        const val COL_FILE_NAME = "file_name"
        const val COL_CONTENT_URI = "content_uri"
        const val COL_LOCAL_PATH = "local_file_path"
        const val COL_CALL_TYPE = "call_type"
        const val COL_DIRECTION = "direction"
        const val COL_CONTACT_NAME = "contact_name"
        const val COL_PHONE_NUMBER = "phone_number"
        const val COL_STARTED_AT = "started_at_ms"
        const val COL_DURATION_MS = "duration_ms"
        const val COL_FILE_SIZE = "file_size_bytes"
        const val COL_AUDIO_SOURCE = "audio_source"
        const val COL_STARRED = "starred"
        const val COL_NOTE = "note"
    }
}
