package tw.personal.autocallrecorder.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FilenameFormatter {

    private val invalidCharsRegex = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+")
    private val whitespaceRegex = Regex("\\s+")

    fun formatRecordingFileName(
        startedAtMillis: Long,
        callType: CallType,
        direction: CallDirection,
        contactName: String,
        phoneNumber: String,
    ): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
        val timestamp = formatter.format(Date(startedAtMillis))
        val typeDirection = buildTypeDirectionTag(callType, direction)
        val rawPeer = contactName.ifBlank { phoneNumber }.ifBlank { "未知聯絡人" }
        val safePeer = sanitizeComponent(rawPeer, maxLength = 32)
        return "${timestamp}_${typeDirection}_${safePeer}.m4a"
    }

    fun buildTypeDirectionTag(callType: CallType, direction: CallDirection): String {
        return when (callType) {
            CallType.SELF_TEST -> "測試"
            CallType.CELLULAR -> when (direction) {
                CallDirection.INCOMING -> "通話來電"
                CallDirection.OUTGOING -> "通話去電"
                CallDirection.UNKNOWN -> "通話"
            }
            CallType.LINE -> when (direction) {
                CallDirection.INCOMING -> "LINE來電"
                CallDirection.OUTGOING -> "LINE去電"
                CallDirection.UNKNOWN -> "LINE通話"
            }
            CallType.OTHER_VOIP -> when (direction) {
                CallDirection.INCOMING -> "網路來電"
                CallDirection.OUTGOING -> "網路去電"
                CallDirection.UNKNOWN -> "網路通話"
            }
        }
    }

    fun sanitizeComponent(input: String, maxLength: Int = 32): String {
        val cleaned = input
            .replace(invalidCharsRegex, "_")
            .replace(whitespaceRegex, "_")
            .trim('_', '.', ' ')
        if (cleaned.isEmpty()) return "未知"
        return if (cleaned.length > maxLength) cleaned.take(maxLength).trimEnd('_', '.') else cleaned
    }
}
