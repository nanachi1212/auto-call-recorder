package tw.personal.autocallrecorder.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import tw.personal.autocallrecorder.AutoCallRecorderApp
import tw.personal.autocallrecorder.core.CallDetectionStateMachine
import tw.personal.autocallrecorder.data.CallDirection

class CallNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        runCatching {
            activeNotifications?.forEach { sbn -> evaluateNotification(sbn, removed = false) }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) evaluateNotification(sbn, removed = false)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null) evaluateNotification(sbn, removed = true)
    }

    private fun evaluateNotification(sbn: StatusBarNotification, removed: Boolean) {
        val app = mapPackageToVoipApp(sbn.packageName) ?: return
        val notif = sbn.notification ?: return
        val extras = notif.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()

        val combined = "$title $text $subText"
        val isCallCategory = notif.category == Notification.CATEGORY_CALL
        val isOngoing = (notif.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val hasCallKeyword = CALL_KEYWORDS.any { kw -> combined.contains(kw, ignoreCase = true) }

        if (!isCallCategory && !(isOngoing && hasCallKeyword)) {
            return
        }

        val direction = when {
            INCOMING_KEYWORDS.any { combined.contains(it, ignoreCase = true) } -> CallDirection.INCOMING
            OUTGOING_KEYWORDS.any { combined.contains(it, ignoreCase = true) } -> CallDirection.OUTGOING
            else -> CallDirection.UNKNOWN
        }

        val callerName = if (title.isNotBlank() && !GENERIC_TITLES.any { title.equals(it, ignoreCase = true) }) {
            title
        } else {
            ""
        }

        val coordinator = (application as AutoCallRecorderApp).coordinator
        coordinator.onVoipNotificationChanged(
            active = !removed,
            app = app,
            callerName = callerName,
            direction = direction,
        )
    }

    private fun mapPackageToVoipApp(pkg: String?): CallDetectionStateMachine.VoipApp? {
        return when (pkg) {
            "jp.naver.line.android" -> CallDetectionStateMachine.VoipApp.LINE
            "com.whatsapp",
            "com.facebook.orca",
            "org.telegram.messenger",
            "com.discord",
            "com.microsoft.teams",
            -> CallDetectionStateMachine.VoipApp.OTHER
            else -> null
        }
    }

    private companion object {
        val CALL_KEYWORDS = listOf(
            "語音通話",
            "視訊通話",
            "通話中",
            "正在通話",
            "來電",
            "撥號中",
            "撥出",
            "Voice call",
            "Video call",
            "Ongoing call",
            "Incoming call",
            "Calling",
            "音声通話",
            "通話中",
        )
        val INCOMING_KEYWORDS = listOf("來電", "Incoming", "着信")
        val OUTGOING_KEYWORDS = listOf("撥出", "撥號", "Calling", "Outgoing", "発信")
        val GENERIC_TITLES = setOf("LINE", "WhatsApp", "Messenger", "Telegram", "Discord", "Teams")
    }
}
