package tw.personal.autocallrecorder.audio

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File

class RecordingStorage(private val context: Context) {

    data class PublishedFile(
        val fileName: String,
        val contentUri: String,
        val localFilePath: String,
        val fileSizeBytes: Long,
    )

    fun createStagingFile(prefix: String = "rec"): File {
        val dir = File(context.filesDir, "staging").apply { mkdirs() }
        return File(dir, "${prefix}_${System.currentTimeMillis()}.m4a")
    }

    fun publishToRecordings(stagingFile: File, finalFileName: String): PublishedFile {
        val resolver = context.contentResolver
        val relativeDir = "${Environment.DIRECTORY_RECORDINGS}/Gemini錄音"

        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, finalFileName)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH, relativeDir)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }

        val mediaUri: Uri? = runCatching {
            resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull()

        if (mediaUri != null) {
            val copied = runCatching {
                resolver.openOutputStream(mediaUri)?.use { out ->
                    stagingFile.inputStream().use { input -> input.copyTo(out) }
                }
                val doneValues = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                }
                resolver.update(mediaUri, doneValues, null, null)
                true
            }.getOrDefault(false)

            if (copied) {
                val size = stagingFile.length()
                runCatching { stagingFile.delete() }
                return PublishedFile(
                    fileName = finalFileName,
                    contentUri = mediaUri.toString(),
                    localFilePath = "",
                    fileSizeBytes = size,
                )
            } else {
                runCatching { resolver.delete(mediaUri, null, null) }
            }
        }

        // Fallback to app-specific external Recordings folder
        val fallbackDir = context.getExternalFilesDir(Environment.DIRECTORY_RECORDINGS)
            ?.let { File(it, "Gemini錄音") }
            ?: File(context.filesDir, "Recordings")
        fallbackDir.mkdirs()
        val destFile = File(fallbackDir, finalFileName)
        stagingFile.copyTo(destFile, overwrite = true)
        runCatching { stagingFile.delete() }

        return PublishedFile(
            fileName = finalFileName,
            contentUri = "",
            localFilePath = destFile.absolutePath,
            fileSizeBytes = destFile.length(),
        )
    }

    fun listOrphanedStagingFiles(): List<File> {
        val dir = File(context.filesDir, "staging")
        if (!dir.exists()) return emptyList()
        return dir.listFiles()?.filter { it.isFile && it.extension == "m4a" && it.length() > 1024L }
            ?: emptyList()
    }
}
