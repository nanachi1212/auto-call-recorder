package tw.personal.autocallrecorder.core

import tw.personal.autocallrecorder.data.CallDirection
import tw.personal.autocallrecorder.data.CallType

class CallDetectionStateMachine {

    enum class CellularState {
        IDLE,
        RINGING,
        OFFHOOK,
    }

    enum class VoipApp {
        NONE,
        LINE,
        OTHER,
    }

    sealed interface Event {
        data class CellularStateChanged(
            val state: CellularState,
            val phoneNumber: String = "",
            val nowMs: Long,
        ) : Event

        data class AudioModeChanged(
            val inCommunication: Boolean,
            val nowMs: Long,
        ) : Event

        data class VoipNotificationChanged(
            val active: Boolean,
            val app: VoipApp,
            val callerName: String = "",
            val direction: CallDirection = CallDirection.UNKNOWN,
            val nowMs: Long,
        ) : Event

        data class ForegroundWindowChanged(
            val app: VoipApp,
            val callerName: String = "",
            val nowMs: Long,
        ) : Event

        data class VoipStopDebounceFired(
            val nowMs: Long,
        ) : Event

        data class SettingsChanged(
            val masterEnabled: Boolean,
            val recordCellular: Boolean,
            val recordLine: Boolean,
            val recordOtherVoip: Boolean,
            val nowMs: Long,
        ) : Event
    }

    sealed interface Command {
        data class StartRecording(
            val callType: CallType,
            val direction: CallDirection,
            val contactName: String,
            val phoneNumber: String,
        ) : Command

        data class UpdateMetadata(
            val contactName: String,
            val phoneNumber: String,
        ) : Command

        data class ScheduleVoipStopCheck(val delayMs: Long) : Command
        data object CancelVoipStopCheck : Command
        data class StopRecording(val reason: String) : Command
    }

    private var cellularState = CellularState.IDLE
    private var previousCellularState = CellularState.IDLE
    private var lastPhoneNumber = ""

    private var inCommunication = false

    private var voipNotifActive = false
    private var voipNotifApp = VoipApp.NONE
    private var voipNotifCaller = ""
    private var voipNotifDirection = CallDirection.UNKNOWN

    private var foregroundVoipApp = VoipApp.NONE
    private var foregroundCaller = ""
    private var foregroundVoipSeenAtMs = 0L

    private var activeRecordingType: CallType? = null
    private var activeContactName = ""
    private var activePhoneNumber = ""

    private var masterEnabled = true
    private var recordCellular = true
    private var recordLine = true
    private var recordOtherVoip = false

    fun onEvent(event: Event): List<Command> {
        val commands = mutableListOf<Command>()
        when (event) {
            is Event.SettingsChanged -> {
                masterEnabled = event.masterEnabled
                recordCellular = event.recordCellular
                recordLine = event.recordLine
                recordOtherVoip = event.recordOtherVoip
                if (!masterEnabled && activeRecordingType != null) {
                    commands += stopActive("disabled_by_user")
                } else {
                    evaluateVoipStart(event.nowMs, commands)
                }
            }

            is Event.CellularStateChanged -> {
                if (event.phoneNumber.isNotBlank()) {
                    lastPhoneNumber = event.phoneNumber
                    if (activeRecordingType == CallType.CELLULAR && activePhoneNumber.isBlank()) {
                        activePhoneNumber = event.phoneNumber
                        commands += Command.UpdateMetadata(activeContactName, activePhoneNumber)
                    }
                }
                if (event.state != cellularState) {
                    previousCellularState = cellularState
                    cellularState = event.state
                }

                when (event.state) {
                    CellularState.IDLE -> {
                        if (activeRecordingType == CallType.CELLULAR) {
                            commands += stopActive("cellular_idle")
                        }
                        lastPhoneNumber = ""
                        evaluateVoipStart(event.nowMs, commands)
                    }

                    CellularState.RINGING -> {
                        // Wait for OFFHOOK so missed/rejected calls do not create recordings.
                    }

                    CellularState.OFFHOOK -> {
                        if (activeRecordingType == CallType.LINE || activeRecordingType == CallType.OTHER_VOIP) {
                            commands += stopActive("cellular_interrupt")
                        }
                        if (activeRecordingType == null && masterEnabled && recordCellular) {
                            val direction = if (previousCellularState == CellularState.RINGING) {
                                CallDirection.INCOMING
                            } else {
                                CallDirection.OUTGOING
                            }
                            activeRecordingType = CallType.CELLULAR
                            activeContactName = ""
                            activePhoneNumber = lastPhoneNumber
                            commands += Command.CancelVoipStopCheck
                            commands += Command.StartRecording(
                                callType = CallType.CELLULAR,
                                direction = direction,
                                contactName = "",
                                phoneNumber = lastPhoneNumber,
                            )
                        }
                    }
                }
            }

            is Event.AudioModeChanged -> {
                inCommunication = event.inCommunication
                if (inCommunication) {
                    commands += Command.CancelVoipStopCheck
                    evaluateVoipStart(event.nowMs, commands)
                } else if (activeRecordingType == CallType.LINE || activeRecordingType == CallType.OTHER_VOIP) {
                    commands += Command.ScheduleVoipStopCheck(VOIP_STOP_DEBOUNCE_MS)
                }
            }

            is Event.VoipNotificationChanged -> {
                voipNotifActive = event.active && event.app != VoipApp.NONE
                voipNotifApp = if (voipNotifActive) event.app else VoipApp.NONE
                voipNotifCaller = if (voipNotifActive) event.callerName else ""
                voipNotifDirection = if (voipNotifActive) event.direction else CallDirection.UNKNOWN

                if (voipNotifActive) {
                    updateActiveVoipCaller(event.callerName, commands)
                    evaluateVoipStart(event.nowMs, commands)
                }
            }

            is Event.ForegroundWindowChanged -> {
                if (event.app != VoipApp.NONE) {
                    foregroundVoipApp = event.app
                    foregroundVoipSeenAtMs = event.nowMs
                    if (event.callerName.isNotBlank()) {
                        foregroundCaller = event.callerName
                        updateActiveVoipCaller(event.callerName, commands)
                    }
                    evaluateVoipStart(event.nowMs, commands)
                }
            }

            is Event.VoipStopDebounceFired -> {
                if (!inCommunication &&
                    (activeRecordingType == CallType.LINE || activeRecordingType == CallType.OTHER_VOIP)
                ) {
                    commands += stopActive("voip_mode_ended")
                }
            }
        }
        return commands
    }

    private fun evaluateVoipStart(nowMs: Long, commands: MutableList<Command>) {
        if (activeRecordingType != null) return
        if (cellularState != CellularState.IDLE) return
        if (!inCommunication) return
        if (!masterEnabled) return

        val recentForegroundValid =
            foregroundVoipApp != VoipApp.NONE && (nowMs - foregroundVoipSeenAtMs) <= VOIP_WINDOW_TTL_MS

        val targetApp = when {
            voipNotifActive -> voipNotifApp
            recentForegroundValid -> foregroundVoipApp
            else -> VoipApp.NONE
        }

        val callType = when (targetApp) {
            VoipApp.LINE -> if (recordLine) CallType.LINE else null
            VoipApp.OTHER -> if (recordOtherVoip) CallType.OTHER_VOIP else null
            VoipApp.NONE -> null
        } ?: return

        val caller = voipNotifCaller.ifBlank {
            if (recentForegroundValid) foregroundCaller else ""
        }
        val direction = if (voipNotifActive) voipNotifDirection else CallDirection.UNKNOWN

        activeRecordingType = callType
        activeContactName = caller
        activePhoneNumber = ""
        commands += Command.CancelVoipStopCheck
        commands += Command.StartRecording(
            callType = callType,
            direction = direction,
            contactName = caller,
            phoneNumber = "",
        )
    }

    private fun updateActiveVoipCaller(callerName: String, commands: MutableList<Command>) {
        if (callerName.isBlank()) return
        if ((activeRecordingType == CallType.LINE || activeRecordingType == CallType.OTHER_VOIP) &&
            activeContactName.isBlank()
        ) {
            activeContactName = callerName
            commands += Command.UpdateMetadata(callerName, activePhoneNumber)
        }
    }

    private fun stopActive(reason: String): Command.StopRecording {
        activeRecordingType = null
        activeContactName = ""
        activePhoneNumber = ""
        return Command.StopRecording(reason)
    }

    companion object {
        const val VOIP_STOP_DEBOUNCE_MS = 1500L
        const val VOIP_WINDOW_TTL_MS = 15_000L
    }
}
