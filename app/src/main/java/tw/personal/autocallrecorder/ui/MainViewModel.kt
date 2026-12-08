package tw.personal.autocallrecorder.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tw.personal.autocallrecorder.AutoCallRecorderApp
import tw.personal.autocallrecorder.audio.RecordingPlayer
import tw.personal.autocallrecorder.core.SetupStatusChecker
import tw.personal.autocallrecorder.data.ActiveRecordingState
import tw.personal.autocallrecorder.data.AppSettings
import tw.personal.autocallrecorder.data.CallType
import tw.personal.autocallrecorder.data.RecordingEntity
import tw.personal.autocallrecorder.data.RecordingFilter
import tw.personal.autocallrecorder.data.SelfTestResult
import tw.personal.autocallrecorder.data.SetupStatus

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AutoCallRecorderApp
    private val coordinator = app.coordinator
    private val recordingRepository = coordinator.recordingRepository
    private val settingsRepository = coordinator.settingsRepository
    private val player = coordinator.recordingPlayer

    private val _searchQuery = MutableStateFlow("")
    private val _filter = MutableStateFlow(RecordingFilter.ALL)
    private val _setupStatus = MutableStateFlow(SetupStatusChecker.check(application))

    data class HomeUiState(
        val recordings: List<RecordingEntity> = emptyList(),
        val totalCount: Int = 0,
        val settings: AppSettings = AppSettings(),
        val activeRecording: ActiveRecordingState = ActiveRecordingState(),
        val playback: RecordingPlayer.PlaybackState = RecordingPlayer.PlaybackState(),
        val setupStatus: SetupStatus = SetupStatus(),
        val searchQuery: String = "",
        val filter: RecordingFilter = RecordingFilter.ALL,
    )

    val homeState: StateFlow<HomeUiState> = combine(
        recordingRepository.recordings,
        settingsRepository.settings,
        coordinator.activeRecording,
        player.state,
        _setupStatus,
        _searchQuery,
        _filter,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val allRecordings = values[0] as List<RecordingEntity>
        val settings = values[1] as AppSettings
        val active = values[2] as ActiveRecordingState
        val playback = values[3] as RecordingPlayer.PlaybackState
        val setup = values[4] as SetupStatus
        val query = values[5] as String
        val filter = values[6] as RecordingFilter

        val filtered = allRecordings.filter { item ->
            val matchesFilter = when (filter) {
                RecordingFilter.ALL -> true
                RecordingFilter.CELLULAR -> item.callType == CallType.CELLULAR
                RecordingFilter.LINE -> item.callType == CallType.LINE || item.callType == CallType.OTHER_VOIP
                RecordingFilter.STARRED -> item.starred
            }
            if (!matchesFilter) return@filter false
            if (query.isBlank()) return@filter true
            val q = query.trim().lowercase()
            item.contactName.lowercase().contains(q) ||
                item.phoneNumber.lowercase().contains(q) ||
                item.note.lowercase().contains(q) ||
                item.fileName.lowercase().contains(q)
        }

        HomeUiState(
            recordings = filtered,
            totalCount = allRecordings.size,
            settings = settings,
            activeRecording = active,
            playback = playback,
            setupStatus = setup,
            searchQuery = query,
            filter = filter,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    val selfTestResult: StateFlow<SelfTestResult> = coordinator.selfTestResult

    fun refreshSetupStatus() {
        _setupStatus.value = SetupStatusChecker.check(app)
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFilter(filter: RecordingFilter) {
        _filter.value = filter
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settingsRepository.update(transform)
    }

    fun togglePlay(entity: RecordingEntity) = player.togglePlay(entity)
    fun seekTo(ms: Int) = player.seekTo(ms)
    fun cyclePlaybackSpeed() = player.cycleSpeed()
    fun dismissPlayer() = player.stopAndDismiss()

    fun toggleStar(id: Long) {
        viewModelScope.launch { recordingRepository.toggleStar(id) }
    }

    fun updateMetadata(id: Long, contactName: String, phoneNumber: String, note: String) {
        viewModelScope.launch { recordingRepository.updateMetadata(id, contactName, phoneNumber, note) }
    }

    fun deleteRecording(entity: RecordingEntity) {
        if (player.state.value.currentRecording?.id == entity.id) {
            player.stopAndDismiss()
        }
        viewModelScope.launch { recordingRepository.deleteRecording(entity) }
    }

    fun runSelfTest() {
        coordinator.runSelfTest()
    }
}
