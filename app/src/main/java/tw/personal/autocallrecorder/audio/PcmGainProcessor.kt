package tw.personal.autocallrecorder.audio

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.tanh

/**
 * Processes 16-bit little-endian mono PCM audio frames in-place.
 * Applies noise-floor gating, quiet-voice adaptive boost, user gain, and a tanh soft limiter
 * to prevent harsh clipping when local voice is much louder than remote earpiece leakage.
 */
object PcmGainProcessor {

    private const val NOISE_FLOOR_NORM = 0.004f // ~131 / 32768
    private const val QUIET_TARGET_NORM = 0.14f

    data class ProcessResult(
        val peakAmplitude: Float,
        val isSilentFrame: Boolean,
    )

    fun isSilentPcm16(samples: ShortArray, length: Int = samples.size): Boolean {
        val count = length.coerceAtMost(samples.size)
        for (i in 0 until count) {
            if (samples[i].toInt() != 0) return false
        }
        return true
    }

    fun processInPlace(
        samples: ShortArray,
        length: Int = samples.size,
        gainBoostFactor: Float = 2.5f,
    ): ProcessResult {
        val count = length.coerceAtMost(samples.size)
        if (count <= 0) return ProcessResult(peakAmplitude = 0f, isSilentFrame = true)

        var rawPeak = 0
        for (i in 0 until count) {
            val absSample = abs(samples[i].toInt())
            if (absSample > rawPeak) rawPeak = absSample
        }
        if (rawPeak == 0) {
            return ProcessResult(peakAmplitude = 0f, isSilentFrame = true)
        }

        val clampedGain = gainBoostFactor.coerceIn(1.0f, 5.0f)
        val rawPeakNorm = rawPeak / 32768f

        // Compute adaptive extra boost for quiet speech above noise floor (e.g., remote earpiece)
        val effectiveGain = if (rawPeakNorm > NOISE_FLOOR_NORM && rawPeakNorm < QUIET_TARGET_NORM) {
            val adaptiveBoost = (QUIET_TARGET_NORM / max(rawPeakNorm, 0.01f)).coerceIn(1.0f, 2.2f)
            (clampedGain * adaptiveBoost).coerceAtMost(6.5f)
        } else {
            clampedGain
        }

        if (effectiveGain <= 1.01f) {
            return ProcessResult(peakAmplitude = rawPeakNorm.coerceIn(0f, 1f), isSilentFrame = false)
        }

        var processedPeak = 0f
        for (i in 0 until count) {
            val norm = samples[i] / 32768f
            val absNorm = abs(norm)

            // Keep ultra-low background hiss unamplified; smoothly ramp above noise floor
            val sampleGain = if (absNorm < NOISE_FLOOR_NORM) {
                1.0f
            } else {
                effectiveGain
            }

            val driven = norm * sampleGain
            // Soft-knee limiter via tanh when driven exceeds 0.65 to prevent digital clipping
            val limited = if (abs(driven) <= 0.65f) {
                driven
            } else {
                val excess = (abs(driven) - 0.65f) / 0.35f
                val compressed = 0.65f + 0.34f * tanh(excess.toDouble()).toFloat()
                if (driven >= 0f) compressed else -compressed
            }

            val clampedOut = (limited * 32767f).toInt().coerceIn(-32768, 32767)
            samples[i] = clampedOut.toShort()
            val outNorm = abs(clampedOut) / 32768f
            if (outNorm > processedPeak) processedPeak = outNorm
        }

        return ProcessResult(
            peakAmplitude = processedPeak.coerceIn(0f, 1f),
            isSilentFrame = false,
        )
    }
}
