package tw.personal.autocallrecorder.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import tw.personal.autocallrecorder.data.CallDirection

class ContactLookupHelper(private val context: Context) {

    data class PeerInfo(
        val contactName: String = "",
        val phoneNumber: String = "",
        val direction: CallDirection = CallDirection.UNKNOWN,
    )

    fun resolvePeer(phoneNumber: String): PeerInfo {
        val trimmed = phoneNumber.trim()
        if (trimmed.isBlank()) return PeerInfo()
        val contactName = lookupContactName(trimmed)
        return PeerInfo(
            contactName = contactName,
            phoneNumber = trimmed,
        )
    }

    fun queryLatestCallLogAfter(callStartedAtMs: Long): PeerInfo {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return PeerInfo()
        }

        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
        )
        val minDate = (callStartedAtMs - 15_000L).coerceAtLeast(0L)
        return runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                "${CallLog.Calls.DATE} >= ?",
                arrayOf(minDate.toString()),
                "${CallLog.Calls.DATE} DESC",
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use PeerInfo()
                val number = cursor.getString(0).orEmpty()
                val cachedName = cursor.getString(1).orEmpty()
                val type = cursor.getInt(2)
                val direction = when (type) {
                    CallLog.Calls.INCOMING_TYPE -> CallDirection.INCOMING
                    CallLog.Calls.OUTGOING_TYPE -> CallDirection.OUTGOING
                    else -> CallDirection.UNKNOWN
                }
                val name = cachedName.ifBlank {
                    if (number.isNotBlank()) lookupContactName(number) else ""
                }
                PeerInfo(
                    contactName = name,
                    phoneNumber = number,
                    direction = direction,
                )
            } ?: PeerInfo()
        }.getOrDefault(PeerInfo())
    }

    fun lookupContactName(phoneNumber: String): String {
        if (phoneNumber.isBlank()) return ""
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return ""
        }
        val uri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(phoneNumber),
        )
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
            }.orEmpty()
        }.getOrDefault("")
    }
}
