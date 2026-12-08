package tw.personal.autocallrecorder.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tw.personal.autocallrecorder.audio.AacM4aRecorderEngine
import tw.personal.autocallrecorder.audio.RecordingPlayer
import tw.personal.autocallrecorder.audio.RecordingStorage
import tw.personal.autocallrecorder.data.ActiveRecordingState
import tw.personal.autocallrecorder.data.CallDirection
import tw.personal.autocallrecorder.data.CallType
import tw.personal.autocallrecorder.data.FilenameFormatter
import tw.personal.autocallrecorder.data.RecordingEntity
import tw.personal.autocallrecorder.data.RecordingRepository
import tw.personal.autocallrecorder.data.SelfTestResult
import tw.personal.autocallrecorder.data.SettingsRepository
import tw.personal.autocallrecorder.service.CallRecordingForegroundService
import java.io.File

class RecordingCoordinator(private val context: Context) {

    val settingsRepository = SettingsRepository(context)
    val recordingRepository = RecordingRepository(context)
    val recordingPlayer = RecordingPlayer(context)
    private val storage = RecordingStorage(context)
    private val contactHelper = ContactLookupHelper(context)
    private val engine = AacM4aRecorderEngine(context)
    private val stateMachine = CallDetectionStateMachine()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val powerManager = context.getSystemService(PowerManager::class.java)

    private val _activeRecording = MutableStateFlow(ActiveRecordingState())
    val activeRecording: StateFlow<ActiveRecordingState> = _activeRecording.asStateFlow()

    private val _selfTestResult = MutableStateFlow(SelfTestResult())
    val selfTestResult: StateFlow<SelfTestResult> = _selfTestResult.asStateFlow()

    @Volatile
    private var accessibilityScope: CoroutineScope? = null

    private var voipStopJob: Job? = null
    private var amplitudeBridgeJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var activeSession: ActiveSession? = null
    private var previousSpeakerState: Boolean? = null

    private data class ActiveSession(
        val callType: CallType,
        var direction: CallDirection,
        var contactName: String,
        var phoneNumber: String,
        val startedAtMillis: Long,
        val stagingFile: File,
        val usingAccessibilityFallback: Boolean,
    )

    init {
        scope.launch {
            settingsRepository.settings.collect { s ->
                dispatchEvent(
                    CallDetectionStateMachine.Event.SettingsChanged(
                        masterEnabled = s.masterAutoRecordEnabled,
                        recordCellular = s.recordCellularCalls,
                        recordLine = s.recordLineCalls,
                        recordOtherVoip = s.recordOtherVoipCalls,
                        nowMs = System.currentTimeMillis(),
                    ),
                )
            }
        }
        scope.launch(Dispatchers.IO) {
            recoverOrphanedStagingFiles()
        }
    }

    fun attachAccessibilityScope(serviceScope: CoroutineScope?) {
        accessibilityScope = serviceScope
    }

    fun onCellularStateChanged(state: CallDetectionStateMachine.CellularState, phoneNumber: String = "") {
        dispatchEvent(
            CallDetectionStateMachine.Event.CellularStateChanged(
                state = state,
                phoneNumber = phoneNumber,
                nowMs = System.currentTimeMillis(),
            ),
        )
    }

    fun onAudioModeChanged(mode: Int) {
        val inComm = mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_IN_CALL
        dispatchEvent(
            CallDetectionStateMachine.Event.AudioModeChanged(
                inCommunication = inComm,
                nowMs = System.currentTimeMillis(),
            ),
        )
    }

    fun onVoipNotificationChanged(
        active: Boolean,
        app: CallDetectionStateMachine.VoipApp,
        callerName: String,
        direction: CallDirection,
    ) {
        dispatchEvent(
            CallDetectionStateMachine.Event.VoipNotificationChanged(
                active = active,
                app = app,
                callerName = callerName,
                direction = direction,
                nowMs = System.currentTimeMillis(),
            ),
        )
    }

    fun onForegroundWindowChanged(app: CallDetectionStateMachine.VoipApp, callerName: String) {
        dispatchEvent(
            CallDetectionStateMachine.Event.ForegroundWindowChanged(
                app = app,
                callerName = callerName,
                nowMs = System.currentTimeMillis(),
            ),
        )
    }

    @Synchronized
    private fun dispatchEvent(event: CallDetectionStateMachine.Event) {
        val commands = stateMachine.onEvent(event)
        for (cmd in commands) {
            when (cmd) {
                is CallDetectionStateMachine.Command.StartRecording -> handleStart(cmd)
                is CallDetectionStateMachine.Command.UpdateMetadata -> handleUpdateMetadata(cmd)
                is CallDetectionStateMachine.Command.ScheduleVoipStopCheck -> scheduleVoipStopCheck(cmd.delayMs)
                is CallDetectionStateMachine.Command.CancelVoipStopCheck -> {
                    voipStopJob?.cancel()
                    voipStopJob = null
                }
                is CallDetectionStateMachine.Command.StopRecording -> handleStop(discardIfTooShort = true)
            }
        }
    }

    private fun handleStart(cmd: CallDetectionStateMachine.Command.StartRecording) {
        if (activeSession != null) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val now = System.currentTimeMillis()
        val settings = settingsRepository.settings.value
        val resolvedPeer = if (cmd.phoneNumber.isNotBlank()) {
            contactHelper.resolvePeer(cmd.phoneNumber)
        } else {
            ContactLookupHelper.PeerInfo()
        }
        val initialName = cmd.contactName.ifBlank { resolvedPeer.contactName }
        val initialNumber = cmd.phoneNumber.ifBlank { resolvedPeer.phoneNumber }

        val sourcePref = when (cmd.callType) {
            CallType.CELLULAR -> settings.cellularSource
            CallType.LINE, CallType.OTHER_VOIP, CallType.SELF_TEST -> settings.voipSource
        }

        val stagingFile = storage.createStagingFile(cmd.callType.name.lowercase())
        val fgsStarted = tryStartForegroundService(cmd.callType, initialName)
        val usingFallback = !fgsStarted

        val started = engine.start(
            outputFile = stagingFile,
            sourcePreference = sourcePref,
            gainBoostProvider = { settingsRepository.settings.value.gainBoostFactor },
        )
        if (!started) {
            runCatching { stagingFile.delete() }
            if (fgsStarted) stopForegroundService()
            return
        }

        acquireWakeLock()
        maybeEnableSpeakerphone(settings.autoSpeakerphoneDuringCall)

        activeSession = ActiveSession(
            callType = cmd.callType,
            direction = cmd.direction,
            contactName = initialName,
            phoneNumber = initialNumber,
            startedAtMillis = now,
            stagingFile = stagingFile,
            usingAccessibilityFallback = usingFallback,
        )

        _activeRecording.value = ActiveRecordingState(
            isRecording = true,
            callType = cmd.callType,
            direction = cmd.direction,
            contactName = initialName.ifBlank { initialNumber },
            startedAtMillis = now,
            activeSourceLabel = sourcePref.labelZh,
            amplitude = 0f,
            usingAccessibilityFallback = usingFallback,
        )

        amplitudeBridgeJob?.cancel()
        amplitudeBridgeJob = scope.launch {
            launch {
                engine.amplitude.collect { amp ->
                    _activeRecording.value = _activeRecording.value.copy(amplitude = amp)
                }
            }
            launch {
                engine.activeSourceLabel.collect { label ->
                    if (label.isNotBlank()) {
                        _activeRecording.value = _activeRecording.value.copy(activeSourceLabel = label)
                    }
                }
            }
        }
    }

    private fun handleUpdateMetadata(cmd: CallDetectionStateMachine.Command.UpdateMetadata) {
        val session = activeSession ?: return
        if (cmd.contactName.isNotBlank()) session.contactName = cmd.contactName
        if (cmd.phoneNumber.isNotBlank()) session.phoneNumber = cmd.phoneNumber
        _activeRecording.value = _activeRecording.value.copy(
            contactName = session.contactName.ifBlank { session.phoneNumber },
        )
    }

    private fun scheduleVoipStopCheck(delayMs: Long) {
        voipStopJob?.cancel()
        voipStopJob = scope.launch {
            delay(delayMs)
            dispatchEvent(CallDetectionStateMachine.Event.VoipStopDebounceFired(System.currentTimeMillis()))
        }
    }

    private fun handleStop(discardIfTooShort: Boolean) {
        val session = activeSession ?: return
        activeSession = null
        voipStopJob?.cancel()
        voipStopJob = null
        amplitudeBridgeJob?.cancel()
        amplitudeBridgeJob = null

        restoreSpeakerphoneIfNeeded()
        _activeRecording.value = ActiveRecordingState()

        val finalizeScope = accessibilityScope ?: scope
        finalizeScope.launch(Dispatchers.IO) {
            try {
                val result = engine.stopAndAwait()
                stopForegroundService()
                releaseWakeLock()

                if (result == null || !result.stagingFile.exists() || result.stagingFile.length() == 0L) {
                    runCatching { session.stagingFile.delete() }
                    return@launch
                }

                val minMs = settingsRepository.settings.value.minDurationSeconds * 1000L
                if (discardIfTooShort && session.callType != CallType.SELF_TEST && result.durationMs < minMs) {
                    runCatching { result.stagingFile.delete() }
                    return@launch
                }

                // For cellular calls, wait briefly for CallLog to settle and enrich caller info
                if (session.callType == CallType.CELLULAR &&
                    (session.contactName.isBlank() || session.phoneNumber.isBlank())
                ) {
                    delay(850L)
                    val logPeer = contactHelper.queryLatestCallLogAfter(session.startedAtMillis)
                    if (session.phoneNumber.isBlank() && logPeer.phoneNumber.isNotBlank()) {
                        session.phoneNumber = logPeer.phoneNumber
                    }
                    if (session.contactName.isBlank() && logPeer.contactName.isNotBlank()) {
                        session.contactName = logPeer.contactName
                    }
                    if (session.direction == CallDirection.UNKNOWN && logPeer.direction != CallDirection.UNKNOWN) {
                        session.direction = logPeer.direction
                    }
                }

                val finalFileName = FilenameFormatter.formatRecordingFileName(
                    startedAtMillis = session.startedAtMillis,
                    callType = session.callType,
                    direction = session.direction,
                    contactName = session.contactName,
                    phoneNumber = session.phoneNumber,
                )
                val published = storage.publishToRecordings(result.stagingFile, finalFileName)
                recordingRepository.addRecording(
                    RecordingEntity(
                        fileName = published.fileName,
                        contentUri = published.contentUri,
                        localFilePath = published.localFilePath,
                        callType = session.callType,
                        direction = session.direction,
                        contactName = session.contactName,
                        phoneNumber = session.phoneNumber,
                        startedAtMillis = session.startedAtMillis,
                        durationMs = result.durationMs,
                        fileSizeBytes = published.fileSizeBytes,
                        audioSourceLabel = result.finalSourceLabel,
                    ),
                )
            } finally {
                releaseWakeLock()
            }
        }
    }

    fun runSelfTest() {
        if (_selfTestResult.value.running || activeSession != null) {
            _selfTestResult.value = SelfTestResult(
                running = false,
                passed = false,
                message = "目前正在通話錄音中，請先結束通話再執行自我測試。",
            )
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            _selfTestResult.value = SelfTestResult(
                running = false,
                passed = false,
                message = "尚未授予麥克風錄音權限，請先完成權限授權。",
            )
            return
        }

        _selfTestResult.value = SelfTestResult(
            running = true,
            passed = null,
            message = "正在錄製 3 秒測試音訊，請對著手機說幾句話...",
        )

        scope.launch(Dispatchers.IO) {
            val startedAt = System.currentTimeMillis()
            val stagingFile = storage.createStagingFile("selftest")
            val sourcePref = settingsRepository.settings.value.cellularSource
            val started = engine.start(
                outputFile = stagingFile,
                sourcePreference = sourcePref,
                gainBoostProvider = { settingsRepository.settings.value.gainBoostFactor },
            )
            if (!started) {
                _selfTestResult.value = SelfTestResult(
                    running = false,
                    passed = false,
                    message = "無法啟動麥克風錄音引擎，請確認沒有其他 App 正在佔用麥克風。",
                )
                return@launch
            }

            delay(3000L)
            val result = engine.stopAndAwait()
            if (result == null || !result.stagingFile.exists() || result.stagingFile.length() == 0L) {
                val err = engine.getLastError()?.localizedMessage ?: "未知原因"
                _selfTestResult.value = SelfTestResult(
                    running = false,
                    passed = false,
                    message = "測試失敗：$err",
                )
                return@launch
            }

            val fileName = FilenameFormatter.formatRecordingFileName(
                startedAtMillis = startedAt,
                callType = CallType.SELF_TEST,
                direction = CallDirection.UNKNOWN,
                contactName = "麥克風測試",
                phoneNumber = "",
            )
            val published = storage.publishToRecordings(result.stagingFile, fileName)
            recordingRepository.addRecording(
                RecordingEntity(
                    fileName = published.fileName,
                    contentUri = published.contentUri,
                    localFilePath = published.localFilePath,
                    callType = CallType.SELF_TEST,
                    direction = CallDirection.UNKNOWN,
                    contactName = "麥克風自我測試",
                    phoneNumber = "",
                    startedAtMillis = startedAt,
                    durationMs = result.durationMs,
                    fileSizeBytes = published.fileSizeBytes,
                    audioSourceLabel = result.finalSourceLabel,
                ),
            )

            val peakPct = (result.peakAmplitude * 100f).toInt().coerceIn(0, 100)
            _selfTestResult.value = if (result.hadNonZeroAudio) {
                SelfTestResult(
                    running = false,
                    passed = true,
                    message = "測試成功！通道「${result.finalSourceLabel}」，最大音量 $peakPct%，已儲存至錄音列表。",
                )
            } else {
                SelfTestResult(
                    running = false,
                    passed = false,
                    message = "錄音檔已生成但訊號為靜音（0%），請改選「標準麥克風」或檢查系統麥克風開關。",
                )
            }
        }
    }

    private fun tryStartForegroundService(callType: CallType, contactName: String): Boolean {
        if (!settingsRepository.settings.value.showRecordingNotification) {
            // Microphone FGS requires a notification on Android; if disabled, run via Accessibility scope
            return false
        }
        val intent = Intent(context, CallRecordingForegroundService::class.java).apply {
            action = CallRecordingForegroundService.ACTION_START
            putExtra(CallRecordingForegroundService.EXTRA_CALL_TYPE, callType.labelZh)
            putExtra(CallRecordingForegroundService.EXTRA_PEER_NAME, contactName)
        }
        return runCatching {
            ContextCompat.startForegroundService(context, intent)
            true
        }.getOrDefault(false)
    }

    private fun stopForegroundService() {
        runCatching {
            context.stopService(Intent(context, CallRecordingForegroundService::class.java))
        }
    }

    private fun acquireWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) return
            val wl = powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "AutoCallRecorder::CallRecordingLock",
            )
            wl?.acquire(4 * 60 * 60 * 1000L) // Max 4h safety timeout
            wakeLock = wl
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    @Suppress("DEPRECATION")
    private fun maybeEnableSpeakerphone(enable: Boolean) {
        if (!enable || audioManager == null) return
        runCatching {
            previousSpeakerState = audioManager.isSpeakerphoneOn
            audioManager.isSpeakerphoneOn = true
        }
    }

    @Suppress("DEPRECATION")
    private fun restoreSpeakerphoneIfNeeded() {
        val prev = previousSpeakerState ?: return
        previousSpeakerState = null
        runCatching {
            audioManager?.isSpeakerphoneOn = prev
        }
    }

    private suspend fun recoverOrphanedStagingFiles() {
        val orphans = storage.listOrphanedStagingFiles()
        for (file in orphans) {
            val timestamp = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
            val name = FilenameFormatter.formatRecordingFileName(
                startedAtMillis = timestamp,
                callType = CallType.CELLULAR,
                direction = CallDirection.UNKNOWN,
                contactName = "未完整結束通話",
                phoneNumber = "",
            )
            val published = storage.publishToRecordings(file, name)
            recordingRepository.addRecording(
                RecordingEntity(
                    fileName = published.fileName,
                    contentUri = published.contentUri,
                    localFilePath = published.localFilePath,
                    callType = CallType.CELLULAR,
                    direction = CallDirection.UNKNOWN,
                    contactName = "系統恢復錄音",
                    phoneNumber = "",
                    startedAtMillis = timestamp,
                    durationMs = 0L,
                    fileSizeBytes = published.fileSizeBytes,
                    audioSourceLabel = "自動恢復",
                ),
            )
        }
    }
}
