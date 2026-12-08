package tw.personal.autocallrecorder.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class RecordingRepository(private val context: Context) {

    private val db = RecordingDatabase(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _recordings = MutableStateFlow<List<RecordingEntity>>(emptyList())
    val recordings: StateFlow<List<RecordingEntity>> = _recordings.asStateFlow()

    init {
        scope.launch {
            reload()
        }
    }

    suspend fun reload() = withContext(Dispatchers.IO) {
        _recordings.value = db.queryAll()
    }

    suspend fun addRecording(entity: RecordingEntity): RecordingEntity = withContext(Dispatchers.IO) {
        val insertedId = db.insert(entity)
        val saved = entity.copy(id = insertedId)
        _recordings.value = db.queryAll()
        saved
    }

    suspend fun toggleStar(id: Long) = withContext(Dispatchers.IO) {
        val current = _recordings.value.firstOrNull { it.id == id } ?: return@withContext
        db.updateStar(id, !current.starred)
        _recordings.value = db.queryAll()
    }

    suspend fun updateMetadata(
        id: Long,
        contactName: String,
        phoneNumber: String,
        note: String,
    ) = withContext(Dispatchers.IO) {
        db.updateContactAndNote(id, contactName.trim(), phoneNumber.trim(), note.trim())
        _recordings.value = db.queryAll()
    }

    suspend fun deleteRecording(entity: RecordingEntity) = withContext(Dispatchers.IO) {
        if (entity.contentUri.isNotBlank()) {
            runCatching {
                context.contentResolver.delete(Uri.parse(entity.contentUri), null, null)
            }
        }
        if (entity.localFilePath.isNotBlank()) {
            runCatching {
                val file = File(entity.localFilePath)
                if (file.exists()) file.delete()
            }
        }
        db.deleteById(entity.id)
        _recordings.value = db.queryAll()
    }
}
