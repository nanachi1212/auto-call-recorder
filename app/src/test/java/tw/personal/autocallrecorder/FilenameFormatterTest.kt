package tw.personal.autocallrecorder

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.personal.autocallrecorder.data.CallDirection
import tw.personal.autocallrecorder.data.CallType
import tw.personal.autocallrecorder.data.FilenameFormatter

class FilenameFormatterTest {

    @Test
    fun sanitizesIllegalCharactersAndFormatsM4a() {
        val name = FilenameFormatter.formatRecordingFileName(
            startedAtMillis = 1765164000000L,
            callType = CallType.LINE,
            direction = CallDirection.INCOMING,
            contactName = "王小/明:*?<>| 測試",
            phoneNumber = "",
        )
        assertTrue(name.endsWith(".m4a"))
        assertTrue(name.contains("_LINE來電_"))
        assertFalse(name.contains("/"))
        assertFalse(name.contains("*"))
        assertFalse(name.contains("?"))
        assertFalse(name.contains(":"))
    }

    @Test
    fun usesPhoneNumberWhenContactNameIsBlank() {
        val name = FilenameFormatter.formatRecordingFileName(
            startedAtMillis = 1765164000000L,
            callType = CallType.CELLULAR,
            direction = CallDirection.OUTGOING,
            contactName = "",
            phoneNumber = "0912345678",
        )
        assertTrue(name.contains("_通話去電_0912345678.m4a"))
    }

    @Test
    fun usesUnknownFallbackWhenBothBlank() {
        val name = FilenameFormatter.formatRecordingFileName(
            startedAtMillis = 1765164000000L,
            callType = CallType.CELLULAR,
            direction = CallDirection.UNKNOWN,
            contactName = "",
            phoneNumber = "",
        )
        assertTrue(name.contains("_未知聯絡人.m4a"))
    }
}
