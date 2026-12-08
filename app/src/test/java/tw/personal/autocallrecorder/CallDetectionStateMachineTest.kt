package tw.personal.autocallrecorder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.personal.autocallrecorder.core.CallDetectionStateMachine
import tw.personal.autocallrecorder.core.CallDetectionStateMachine.CellularState
import tw.personal.autocallrecorder.core.CallDetectionStateMachine.Command
import tw.personal.autocallrecorder.core.CallDetectionStateMachine.Event
import tw.personal.autocallrecorder.core.CallDetectionStateMachine.VoipApp
import tw.personal.autocallrecorder.data.CallDirection
import tw.personal.autocallrecorder.data.CallType

class CallDetectionStateMachineTest {

    @Test
    fun cellularIncomingFlow_startsOnOffhookAndStopsOnIdle() {
        val sm = CallDetectionStateMachine()

        val ringingCmds = sm.onEvent(Event.CellularStateChanged(CellularState.RINGING, "0912345678", 1000L))
        assertTrue(ringingCmds.isEmpty())

        val offhookCmds = sm.onEvent(Event.CellularStateChanged(CellularState.OFFHOOK, "", 2000L))
        val start = offhookCmds.filterIsInstance<Command.StartRecording>().single()
        assertEquals(CallType.CELLULAR, start.callType)
        assertEquals(CallDirection.INCOMING, start.direction)
        assertEquals("0912345678", start.phoneNumber)

        val idleCmds = sm.onEvent(Event.CellularStateChanged(CellularState.IDLE, "", 10000L))
        assertTrue(idleCmds.any { it is Command.StopRecording })
    }

    @Test
    fun cellularOutgoingFlow_startsWithoutRinging() {
        val sm = CallDetectionStateMachine()
        val cmds = sm.onEvent(Event.CellularStateChanged(CellularState.OFFHOOK, "0212345678", 1000L))
        val start = cmds.filterIsInstance<Command.StartRecording>().single()
        assertEquals(CallType.CELLULAR, start.callType)
        assertEquals(CallDirection.OUTGOING, start.direction)
    }

    @Test
    fun missedIncomingCall_neverStartsRecording() {
        val sm = CallDetectionStateMachine()
        sm.onEvent(Event.CellularStateChanged(CellularState.RINGING, "0912345678", 1000L))
        val idleCmds = sm.onEvent(Event.CellularStateChanged(CellularState.IDLE, "", 5000L))
        assertTrue(idleCmds.none { it is Command.StartRecording })
    }

    @Test
    fun lineCallWithNotificationAndCommunicationMode_startsAndUpdatesMetadata() {
        val sm = CallDetectionStateMachine()

        // LINE call notification arrives before MODE_IN_COMMUNICATION
        val notifCmds = sm.onEvent(
            Event.VoipNotificationChanged(
                active = true,
                app = VoipApp.LINE,
                callerName = "王小明",
                direction = CallDirection.INCOMING,
                nowMs = 1000L,
            ),
        )
        assertTrue(notifCmds.none { it is Command.StartRecording })

        val audioCmds = sm.onEvent(Event.AudioModeChanged(inCommunication = true, nowMs = 1500L))
        val start = audioCmds.filterIsInstance<Command.StartRecording>().single()
        assertEquals(CallType.LINE, start.callType)
        assertEquals(CallDirection.INCOMING, start.direction)
        assertEquals("王小明", start.contactName)
    }

    @Test
    fun lineVoiceMessagePlaybackWithoutCommunicationMode_doesNotRecord() {
        val sm = CallDetectionStateMachine()
        val windowCmds = sm.onEvent(Event.ForegroundWindowChanged(VoipApp.LINE, "王小明", 1000L))
        assertTrue(windowCmds.none { it is Command.StartRecording })

        val audioCmds = sm.onEvent(Event.AudioModeChanged(inCommunication = false, nowMs = 1200L))
        assertTrue(audioCmds.none { it is Command.StartRecording })
    }

    @Test
    fun lineAudioRouteToggle_debouncedAndCancelledIfModeResumes() {
        val sm = CallDetectionStateMachine()
        sm.onEvent(Event.ForegroundWindowChanged(VoipApp.LINE, "LINE 好友", 1000L))
        val startCmds = sm.onEvent(Event.AudioModeChanged(inCommunication = true, nowMs = 1500L))
        assertTrue(startCmds.any { it is Command.StartRecording })

        // Momentary mode drop when switching speaker/bluetooth
        val dropCmds = sm.onEvent(Event.AudioModeChanged(inCommunication = false, nowMs = 5000L))
        assertTrue(dropCmds.any { it is Command.ScheduleVoipStopCheck })
        assertTrue(dropCmds.none { it is Command.StopRecording })

        // Mode resumes within debounce window -> cancels stop
        val resumeCmds = sm.onEvent(Event.AudioModeChanged(inCommunication = true, nowMs = 5600L))
        assertTrue(resumeCmds.any { it is Command.CancelVoipStopCheck })

        // Stale debounce firing must not stop while inCommunication is true
        val staleDebounce = sm.onEvent(Event.VoipStopDebounceFired(6600L))
        assertTrue(staleDebounce.none { it is Command.StopRecording })

        // Real call end
        sm.onEvent(Event.AudioModeChanged(inCommunication = false, nowMs = 20000L))
        val stopCmds = sm.onEvent(Event.VoipStopDebounceFired(21600L))
        assertTrue(stopCmds.any { it is Command.StopRecording })
    }

    @Test
    fun cellularOffhookInterruptsActiveLineRecordingCleanly() {
        val sm = CallDetectionStateMachine()
        sm.onEvent(Event.ForegroundWindowChanged(VoipApp.LINE, "Alice", 1000L))
        sm.onEvent(Event.AudioModeChanged(inCommunication = true, nowMs = 1200L))

        val interruptCmds = sm.onEvent(Event.CellularStateChanged(CellularState.OFFHOOK, "0988", 5000L))
        assertEquals(3, interruptCmds.size)
        assertTrue(interruptCmds[0] is Command.StopRecording)
        assertEquals(Command.CancelVoipStopCheck, interruptCmds[1])
        val nextStart = interruptCmds[2] as Command.StartRecording
        assertEquals(CallType.CELLULAR, nextStart.callType)
    }
}
