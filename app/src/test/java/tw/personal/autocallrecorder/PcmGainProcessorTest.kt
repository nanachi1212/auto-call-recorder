package tw.personal.autocallrecorder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.personal.autocallrecorder.audio.PcmGainProcessor
import kotlin.math.abs

class PcmGainProcessorTest {

    @Test
    fun silentBuffer_isDetectedAsSilentAndUnchanged() {
        val samples = ShortArray(512) { 0 }
        val res = PcmGainProcessor.processInPlace(samples, gainBoostFactor = 3.0f)
        assertTrue(res.isSilentFrame)
        assertEquals(0f, res.peakAmplitude, 0.0001f)
        assertTrue(samples.all { it.toInt() == 0 })
    }

    @Test
    fun quietVoice_isBoostedWithoutClipping() {
        val samples = shortArrayOf(400, -400, 800, -800, 1200, -1200)
        val originalMax = samples.maxOf { abs(it.toInt()) }
        val res = PcmGainProcessor.processInPlace(samples, gainBoostFactor = 2.5f)
        assertFalse(res.isSilentFrame)
        val boostedMax = samples.maxOf { abs(it.toInt()) }
        assertTrue("Expected boostedMax ($boostedMax) > originalMax ($originalMax)", boostedMax > originalMax * 2)
        assertTrue(boostedMax <= 32767)
    }

    @Test
    fun loudVoice_isSoftLimitedBelowInt16Max() {
        val samples = shortArrayOf(28000, -28000, 32000, -32000)
        val res = PcmGainProcessor.processInPlace(samples, gainBoostFactor = 5.0f)
        assertFalse(res.isSilentFrame)
        for (s in samples) {
            assertTrue(s.toInt() in -32768..32767)
        }
        assertTrue(res.peakAmplitude in 0.8f..1.0f)
    }
}
