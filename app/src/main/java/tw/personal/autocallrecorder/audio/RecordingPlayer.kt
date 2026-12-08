package tw.personal.autocallrecorder.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import tw.personal.autocallrecorder.data.RecordingEntity
import java.io.File

class RecordingPlayer(private val context: Context) {

    data class PlaybackState(
        val currentRecording: RecordingEntity? = null,
        val isPlaying: Boolean = false,
        val positionMs: Int = 0,
        val durationMs: Int = 0,
        val speed: Float = 1.0f,
        val errorMessage: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var tickerJob: Job? = null

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    fun togglePlay(recording: RecordingEntity) {
        val current = _state.value.currentRecording
        if (current?.id == recording.id && mediaPlayer != null) {
            if (_state.value.isPlaying) pause() else resume()
            return
        }
        startNew(recording)
    }

    private fun startNew(recording: RecordingEntity) {
        releasePlayer()
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build(),
            )
            when {
                recording.contentUri.isNotBlank() -> {
                    player.setDataSource(context, Uri.parse(recording.contentUri))
                }
                recording.localFilePath.isNotBlank() && File(recording.localFilePath).exists() -> {
                    player.setDataSource(recording.localFilePath)
                }
                else -> {
                    player.release()
                    _state.update {
                        it.copy(
                            currentRecording = recording,
                            isPlaying = false,
                            errorMessage = "找不到錄音檔案，可能已被系統或檔案管理員刪除。",
                        )
                    }
                    return
                }
            }

            player.prepare()
            val speed = _state.value.speed
            if (speed != 1.0f) {
                runCatching {
                    player.playbackParams = PlaybackParams().setSpeed(speed)
                }
            }
            player.setOnCompletionListener {
                tickerJob?.cancel()
                _state.update {
                    it.copy(
                        isPlaying = false,
                        positionMs = 0,
                    )
                }
            }
            player.start()
            mediaPlayer = player
            _state.update {
                it.copy(
                    currentRecording = recording,
                    isPlaying = true,
                    positionMs = 0,
                    durationMs = player.duration.coerceAtLeast(recording.durationMs.toInt()),
                    errorMessage = null,
                )
            }
            startTicker()
        } catch (t: Throwable) {
            runCatching { player.release() }
            _state.update {
                it.copy(
                    currentRecording = recording,
                    isPlaying = false,
                    errorMessage = "無法播放錄音：${t.localizedMessage ?: "未知錯誤"}",
                )
            }
        }
    }

    fun pause() {
        val player = mediaPlayer ?: return
        runCatching {
            if (player.isPlaying) player.pause()
        }
        tickerJob?.cancel()
        _state.update { it.copy(isPlaying = false) }
    }

    fun resume() {
        val player = mediaPlayer ?: return
        runCatching {
            player.start()
            _state.update { it.copy(isPlaying = true) }
            startTicker()
        }
    }

    fun seekTo(positionMs: Int) {
        val player = mediaPlayer ?: return
        runCatching {
            player.seekTo(positionMs)
            _state.update { it.copy(positionMs = positionMs) }
        }
    }

    fun cycleSpeed() {
        val nextSpeed = when (_state.value.speed) {
            1.0f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        _state.update { it.copy(speed = nextSpeed) }
        val player = mediaPlayer ?: return
        runCatching {
            val wasPlaying = player.isPlaying
            player.playbackParams = PlaybackParams().setSpeed(nextSpeed)
            if (!wasPlaying) player.pause()
        }
    }

    fun stopAndDismiss() {
        releasePlayer()
        _state.value = PlaybackState()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val player = mediaPlayer ?: break
                runCatching {
                    _state.update {
                        it.copy(
                            positionMs = player.currentPosition,
                            durationMs = player.duration.coerceAtLeast(it.durationMs),
                        )
                    }
                }
                delay(200L)
            }
        }
    }

    private fun releasePlayer() {
        tickerJob?.cancel()
        tickerJob = null
        mediaPlayer?.let { p ->
            runCatching { if (p.isPlaying) p.stop() }
            runCatching { p.release() }
        }
        mediaPlayer = null
    }
}
