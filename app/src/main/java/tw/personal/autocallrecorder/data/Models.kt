package tw.personal.autocallrecorder.data

enum class CallType(val labelZh: String, val fileTag: String) {
    CELLULAR("一般通話", "通話"),
    LINE("LINE 語音", "LINE"),
    OTHER_VOIP("其他網路通話", "VoIP"),
    SELF_TEST("自我測試", "測試"),
}

enum class CallDirection(val labelZh: String) {
    INCOMING("來電"),
    OUTGOING("去電"),
    UNKNOWN("通話"),
}

enum class AudioSourcePreference(val labelZh: String, val descriptionZh: String) {
    SAMSUNG_AUTO(
        labelZh = "三星智慧自動切換（推薦）",
        descriptionZh = "優先使用語音辨識通道（Voice Recognition），若前 2 秒偵測靜音則自動切換通話音訊或麥克風。",
    ),
    VOICE_RECOGNITION(
        labelZh = "語音辨識 (Voice Recognition)",
        descriptionZh = "Samsung S23U / S26U 搭配無障礙服務最常成功錄下雙方聲音的通道。",
    ),
    VOICE_COMMUNICATION(
        labelZh = "通話音訊 (Voice Communication)",
        descriptionZh = "VoIP 與軟體通話專用通道，若 LINE 聲音偏小可改選此項。",
    ),
    MIC(
        labelZh = "標準麥克風 (Mic)",
        descriptionZh = "標準麥克風收音，開擴音時最穩定。",
    ),
}

enum class RecordingFilter(val labelZh: String) {
    ALL("全部"),
    CELLULAR("一般通話"),
    LINE("LINE"),
    STARRED("已加星號"),
}

data class AppSettings(
    val masterAutoRecordEnabled: Boolean = true,
    val recordCellularCalls: Boolean = true,
    val recordLineCalls: Boolean = true,
    val recordOtherVoipCalls: Boolean = false,
    val cellularSource: AudioSourcePreference = AudioSourcePreference.SAMSUNG_AUTO,
    val voipSource: AudioSourcePreference = AudioSourcePreference.SAMSUNG_AUTO,
    val gainBoostFactor: Float = 2.5f,
    val autoSpeakerphoneDuringCall: Boolean = false,
    val minDurationSeconds: Int = 2,
    val showRecordingNotification: Boolean = true,
)

data class RecordingEntity(
    val id: Long = 0L,
    val fileName: String,
    val contentUri: String,
    val localFilePath: String,
    val callType: CallType,
    val direction: CallDirection,
    val contactName: String,
    val phoneNumber: String,
    val startedAtMillis: Long,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val audioSourceLabel: String,
    val starred: Boolean = false,
    val note: String = "",
)

data class ActiveRecordingState(
    val isRecording: Boolean = false,
    val callType: CallType = CallType.CELLULAR,
    val direction: CallDirection = CallDirection.UNKNOWN,
    val contactName: String = "",
    val startedAtMillis: Long = 0L,
    val activeSourceLabel: String = "",
    val amplitude: Float = 0f,
    val usingAccessibilityFallback: Boolean = false,
)

data class SetupStatus(
    val recordAudioGranted: Boolean = false,
    val readPhoneStateGranted: Boolean = false,
    val postNotificationsGranted: Boolean = true,
    val readCallLogGranted: Boolean = false,
    val readContactsGranted: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val notificationListenerEnabled: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
    val isSamsungDevice: Boolean = false,
    val deviceModel: String = "",
) {
    val corePermissionsGranted: Boolean
        get() = recordAudioGranted && readPhoneStateGranted && postNotificationsGranted

    val isReadyForAutoRecord: Boolean
        get() = corePermissionsGranted &&
            accessibilityEnabled &&
            notificationListenerEnabled &&
            batteryOptimizationIgnored

    val completedStepCount: Int
        get() = listOf(
            corePermissionsGranted,
            accessibilityEnabled,
            notificationListenerEnabled,
            batteryOptimizationIgnored,
        ).count { it }
}

data class SelfTestResult(
    val running: Boolean = false,
    val passed: Boolean? = null,
    val message: String = "",
)
