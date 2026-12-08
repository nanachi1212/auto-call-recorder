package tw.personal.autocallrecorder.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tw.personal.autocallrecorder.data.AudioSourcePreference
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * Captures 16-bit mono PCM via AudioRecord, boosts quiet speech with PcmGainProcessor,
 * and encodes real-time AAC-LC audio into an .m4a file using MediaCodec + MediaMuxer.
 *
 * Includes a 2.0s live zero-frame watchdog for Samsung devices: if the active AudioSource
 * yields only digital zeros during a call, it seamlessly re-opens AudioRecord with the next
 * fallback source inside the same recording session.
 */
class AacM4aRecorderEngine(private val context: Context) {

    data class CaptureSessionResult(
        val stagingFile: File,
        val durationMs: Long,
        val finalSourceLabel: String,
        val hadNonZeroAudio: Boolean,
        val peakAmplitude: Float,
    )

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _activeSourceLabel = MutableStateFlow("")
    val activeSourceLabel: StateFlow<String> = _activeSourceLabel.asStateFlow()

    private val stopRequested = AtomicBoolean(false)
    private var workerThread: Thread? = null

    @Volatile
    private var lastResult: CaptureSessionResult? = null

    @Volatile
    private var lastError: Throwable? = null

    fun start(
        outputFile: File,
        sourcePreference: AudioSourcePreference,
        gainBoostProvider: () -> Float,
    ): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        if (workerThread?.isAlive == true) return false

        outputFile.parentFile?.mkdirs()
        stopRequested.set(false)
        lastResult = null
        lastError = null
        _amplitude.value = 0f

        val thread = Thread(
            {
                try {
                    lastResult = recordLoop(outputFile, sourcePreference, gainBoostProvider)
                } catch (t: Throwable) {
                    lastError = t
                } finally {
                    _amplitude.value = 0f
                }
            },
            "AutoCallRecorder-Audio",
        )
        workerThread = thread
        thread.start()
        return true
    }

    fun stopAndAwait(): CaptureSessionResult? {
        stopRequested.set(true)
        val thread = workerThread
        if (thread != null) {
            runCatching { thread.join(4500L) }
            workerThread = null
        }
        return lastResult
    }

    fun getLastError(): Throwable? = lastError

    private fun recordLoop(
        outputFile: File,
        sourcePreference: AudioSourcePreference,
        gainBoostProvider: () -> Float,
    ): CaptureSessionResult {
        val candidates = buildSourceCandidates(sourcePreference)
        var candidateIndex = 0

        var sampleRate = 44100
        var activeRecord: AudioRecord? = null
        var currentSource = candidates.first()

        while (candidateIndex < candidates.size) {
            val candidate = candidates[candidateIndex]
            val opened = openAudioRecord(candidate.audioSource)
            if (opened != null) {
                activeRecord = opened.first
                sampleRate = opened.second
                currentSource = candidate
                break
            }
            candidateIndex++
        }

        val initialRecord = activeRecord
            ?: throw IllegalStateException("無法開啟任何麥克風音訊通道")

        _activeSourceLabel.value = currentSource.labelZh

        val codec = createAacEncoder(sampleRate)
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        var totalSamplesWritten = 0L
        var hadNonZeroAudio = false
        var maxPeak = 0f
        var silentSamplesForCurrentSource = 0L
        val silenceWatchdogThresholdSamples = sampleRate * 2L // 2.0 seconds
        val startWallMs = System.currentTimeMillis()

        val minBufBytes = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)
        val readShorts = ShortArray((minBufBytes / 2).coerceIn(1024, 4096))
        val pcmByteBuffer = ByteArray(readShorts.size * 2)

        var record = initialRecord
        try {
            codec.start()
            record.startRecording()

            val bufferInfo = MediaCodec.BufferInfo()
            var eosSent = false

            while (!eosSent) {
                if (stopRequested.get()) {
                    eosSent = true
                    queueEndOfStream(codec, totalSamplesWritten, sampleRate)
                } else {
                    val readCount = record.read(readShorts, 0, readShorts.size)
                    if (readCount > 0) {
                        val processed = PcmGainProcessor.processInPlace(
                            samples = readShorts,
                            length = readCount,
                            gainBoostFactor = gainBoostProvider(),
                        )
                        _amplitude.value = processed.peakAmplitude
                        if (processed.peakAmplitude > maxPeak) maxPeak = processed.peakAmplitude

                        if (processed.isSilentFrame) {
                            silentSamplesForCurrentSource += readCount
                        } else {
                            hadNonZeroAudio = true
                            silentSamplesForCurrentSource = 0L
                        }

                        // Samsung watchdog: if current source yields 2.0s of pure digital zeros,
                        // seamlessly switch to the next fallback AudioSource in the chain.
                        if (!hadNonZeroAudio &&
                            silentSamplesForCurrentSource >= silenceWatchdogThresholdSamples &&
                            candidateIndex + 1 < candidates.size
                        ) {
                            val nextIdx = candidateIndex + 1
                            val nextCandidate = candidates[nextIdx]
                            val reopened = openAudioRecord(nextCandidate.audioSource, preferredRate = sampleRate)
                            if (reopened != null) {
                                runCatching {
                                    record.stop()
                                    record.release()
                                }
                                record = reopened.first
                                record.startRecording()
                                candidateIndex = nextIdx
                                currentSource = nextCandidate
                                _activeSourceLabel.value = currentSource.labelZh
                                silentSamplesForCurrentSource = 0L
                            } else {
                                candidateIndex = nextIdx
                            }
                        }

                        // Convert ShortArray -> Little-Endian ByteArray
                        for (i in 0 until readCount) {
                            val s = readShorts[i].toInt()
                            pcmByteBuffer[i * 2] = (s and 0xFF).toByte()
                            pcmByteBuffer[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
                        }

                        feedCodecInput(
                            codec = codec,
                            pcmBytes = pcmByteBuffer,
                            byteCount = readCount * 2,
                            ptsUs = (totalSamplesWritten * 1_000_000L) / sampleRate,
                        )
                        totalSamplesWritten += readCount
                    } else if (readCount < 0) {
                        // AudioRecord error — stop gracefully
                        eosSent = true
                        queueEndOfStream(codec, totalSamplesWritten, sampleRate)
                    }
                }

                val drainResult = drainCodecOutput(
                    codec = codec,
                    muxer = muxer,
                    bufferInfo = bufferInfo,
                    currentTrackIndex = trackIndex,
                    isMuxerStarted = muxerStarted,
                )
                trackIndex = drainResult.trackIndex
                muxerStarted = drainResult.muxerStarted
                if (drainResult.eosReached) break
            }

            runCatching {
                record.stop()
                record.release()
            }
        } finally {
            runCatching { record.release() }
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }

        val durationMs = max(
            System.currentTimeMillis() - startWallMs,
            (totalSamplesWritten * 1000L) / sampleRate,
        )
        return CaptureSessionResult(
            stagingFile = outputFile,
            durationMs = durationMs,
            finalSourceLabel = currentSource.labelZh,
            hadNonZeroAudio = hadNonZeroAudio,
            peakAmplitude = maxPeak,
        )
    }

    private fun openAudioRecord(
        audioSource: Int,
        preferredRate: Int? = null,
    ): Pair<AudioRecord, Int>? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        val rates = if (preferredRate != null) listOf(preferredRate) else listOf(44100, 16000)
        for (rate in rates) {
            val minBuf = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuf <= 0) continue
            val record = runCatching {
                AudioRecord(
                    audioSource,
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2,
                )
            }.getOrNull() ?: continue

            if (record.state == AudioRecord.STATE_INITIALIZED) {
                return record to rate
            }
            runCatching { record.release() }
        }
        return null
    }

    private fun createAacEncoder(sampleRate: Int): MediaCodec {
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            sampleRate,
            1,
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        return codec
    }

    private fun feedCodecInput(
        codec: MediaCodec,
        pcmBytes: ByteArray,
        byteCount: Int,
        ptsUs: Long,
    ) {
        var offset = 0
        while (offset < byteCount) {
            val inputIndex = codec.dequeueInputBuffer(10_000L)
            if (inputIndex < 0) break
            val inputBuf: ByteBuffer = codec.getInputBuffer(inputIndex) ?: break
            inputBuf.clear()
            inputBuf.order(ByteOrder.LITTLE_ENDIAN)
            val toWrite = (byteCount - offset).coerceAtMost(inputBuf.remaining())
            inputBuf.put(pcmBytes, offset, toWrite)
            codec.queueInputBuffer(inputIndex, 0, toWrite, ptsUs, 0)
            offset += toWrite
        }
    }

    private fun queueEndOfStream(
        codec: MediaCodec,
        totalSamples: Long,
        sampleRate: Int,
    ) {
        val inputIndex = codec.dequeueInputBuffer(20_000L)
        if (inputIndex >= 0) {
            codec.queueInputBuffer(
                inputIndex,
                0,
                0,
                (totalSamples * 1_000_000L) / sampleRate,
                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
            )
        }
    }

    private data class DrainResult(
        val trackIndex: Int,
        val muxerStarted: Boolean,
        val eosReached: Boolean,
    )

    private fun drainCodecOutput(
        codec: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        currentTrackIndex: Int,
        isMuxerStarted: Boolean,
    ): DrainResult {
        var trackIndex = currentTrackIndex
        var muxerStarted = isMuxerStarted
        var eos = false

        while (true) {
            val outIndex = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                outIndex >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIndex)
                    val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (outBuf != null && !isConfig && bufferInfo.size > 0 && muxerStarted && trackIndex >= 0) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                    }
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        eos = true
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (eos) break
                }
            }
        }
        return DrainResult(trackIndex, muxerStarted, eos)
    }

    private data class SourceCandidate(
        val audioSource: Int,
        val labelZh: String,
    )

    private fun buildSourceCandidates(pref: AudioSourcePreference): List<SourceCandidate> {
        val voiceRec = SourceCandidate(MediaRecorder.AudioSource.VOICE_RECOGNITION, "語音辨識")
        val voiceComm = SourceCandidate(MediaRecorder.AudioSource.VOICE_COMMUNICATION, "通話音訊")
        val mic = SourceCandidate(MediaRecorder.AudioSource.MIC, "標準麥克風")

        return when (pref) {
            AudioSourcePreference.SAMSUNG_AUTO -> listOf(voiceRec, voiceComm, mic)
            AudioSourcePreference.VOICE_RECOGNITION -> listOf(voiceRec, mic)
            AudioSourcePreference.VOICE_COMMUNICATION -> listOf(voiceComm, voiceRec, mic)
            AudioSourcePreference.MIC -> listOf(mic)
        }
    }
}
