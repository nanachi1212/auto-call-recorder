package tw.personal.autocallrecorder.service

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import tw.personal.autocallrecorder.AutoCallRecorderApp
import tw.personal.autocallrecorder.core.CallDetectionStateMachine
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

class CallRecorderAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val callbackExecutor = Executors.newSingleThreadExecutor()

    private var audioManager: AudioManager? = null
    private var telephonyManager: TelephonyManager? = null
    private var modeChangedListener: AudioManager.OnModeChangedListener? = null
    private var telephonyCallback: CallStateTelephonyCallback? = null

    private inner class CallStateTelephonyCallback :
        TelephonyCallback(),
        TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
            val mapped = when (state) {
                TelephonyManager.CALL_STATE_RINGING -> CallDetectionStateMachine.CellularState.RINGING
                TelephonyManager.CALL_STATE_OFFHOOK -> CallDetectionStateMachine.CellularState.OFFHOOK
                else -> CallDetectionStateMachine.CellularState.IDLE
            }
            coordinator().onCellularStateChanged(mapped)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        coordinator().attachAccessibilityScope(serviceScope)

        audioManager = getSystemService(AudioManager::class.java)
        telephonyManager = getSystemService(TelephonyManager::class.java)

        registerAudioModeListener()
        registerTelephonyListenerIfPermitted()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        val voipApp = when (pkg) {
            LINE_PACKAGE -> CallDetectionStateMachine.VoipApp.LINE
            in OTHER_VOIP_PACKAGES -> CallDetectionStateMachine.VoipApp.OTHER
            else -> return
        }

        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        val inspected = inspectCallWindow(root)
        if (inspected.isCallScreen) {
            coordinator().onForegroundWindowChanged(voipApp, inspected.callerHint)
        }
    }

    override fun onInterrupt() {
        // Nothing to interrupt
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanupListeners()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanupListeners()
        instanceRef = null
        coordinator().attachAccessibilityScope(null)
        serviceScope.cancel()
        callbackExecutor.shutdownNow()
        super.onDestroy()
    }

    fun registerTelephonyListenerIfPermitted() {
        if (telephonyCallback != null) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val tm = telephonyManager ?: return
        val cb = CallStateTelephonyCallback()
        runCatching {
            tm.registerTelephonyCallback(callbackExecutor, cb)
            telephonyCallback = cb
        }
    }

    private fun registerAudioModeListener() {
        val am = audioManager ?: return
        if (modeChangedListener != null) return
        val listener = AudioManager.OnModeChangedListener { mode ->
            coordinator().onAudioModeChanged(mode)
        }
        runCatching {
            am.addOnModeChangedListener(callbackExecutor, listener)
            modeChangedListener = listener
            coordinator().onAudioModeChanged(am.mode)
        }
    }

    private fun cleanupListeners() {
        modeChangedListener?.let { listener ->
            runCatching { audioManager?.removeOnModeChangedListener(listener) }
        }
        modeChangedListener = null

        telephonyCallback?.let { cb ->
            runCatching { telephonyManager?.unregisterTelephonyCallback(cb) }
        }
        telephonyCallback = null
    }

    private data class WindowInspection(
        val isCallScreen: Boolean,
        val callerHint: String,
    )

    private fun inspectCallWindow(root: AccessibilityNodeInfo): WindowInspection {
        val texts = ArrayList<String>(16)
        collectNodeTexts(root, texts, depth = 0)
        if (texts.isEmpty()) return WindowInspection(false, "")

        val hasCallKeyword = texts.any { text ->
            CALL_KEYWORDS.any { kw -> text.contains(kw, ignoreCase = true) }
        }
        if (!hasCallKeyword) return WindowInspection(false, "")

        val callerHint = texts.firstOrNull { candidate ->
            candidate.length in 1..28 &&
                !CALL_KEYWORDS.any { kw -> candidate.equals(kw, ignoreCase = true) } &&
                !TIMER_REGEX.matches(candidate) &&
                !IGNORED_UI_LABELS.any { candidate.contains(it, ignoreCase = true) }
        }.orEmpty()

        return WindowInspection(isCallScreen = true, callerHint = callerHint)
    }

    private fun collectNodeTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 7 || out.size >= 24) return
        val text = node.text?.toString()?.trim()
        if (!text.isNullOrEmpty()) {
            out += text
        }
        val childCount = node.childCount.coerceAtMost(20)
        for (i in 0 until childCount) {
            collectNodeTexts(node.getChild(i), out, depth + 1)
        }
    }

    private fun coordinator() = (application as AutoCallRecorderApp).coordinator

    companion object {
        const val LINE_PACKAGE = "jp.naver.line.android"
        private val OTHER_VOIP_PACKAGES = setOf(
            "com.whatsapp",
            "com.facebook.orca",
            "org.telegram.messenger",
            "com.discord",
            "com.microsoft.teams",
        )
        private val CALL_KEYWORDS = listOf(
            "語音通話",
            "通話中",
            "正在撥號",
            "來電",
            "擴音",
            "靜音",
            "掛斷",
            "結束通話",
            "Voice call",
            "Calling",
            "Speaker",
            "Mute",
            "End call",
            "通話時間",
            "音声通話",
            "通話中",
        )
        private val IGNORED_UI_LABELS = listOf(
            "擴音", "靜音", "視訊", "掛斷", "結束", "Speaker", "Mute", "Video", "Keypad", "按鍵",
        )
        private val TIMER_REGEX = Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$")

        @Volatile
        private var instanceRef: WeakReference<CallRecorderAccessibilityService>? = null

        fun refreshPermissions() {
            instanceRef?.get()?.registerTelephonyListenerIfPermitted()
        }
    }
}
