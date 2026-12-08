package tw.personal.autocallrecorder.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(loadFromPrefs())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) {
        _settings.update { current ->
            val updated = transform(current).let { raw ->
                raw.copy(
                    gainBoostFactor = raw.gainBoostFactor.coerceIn(1.0f, 5.0f),
                    minDurationSeconds = raw.minDurationSeconds.coerceIn(0, 30),
                )
            }
            saveToPrefs(updated)
            updated
        }
    }

    private fun loadFromPrefs(): AppSettings {
        val cellularName = prefs.getString(KEY_CELLULAR_SOURCE, AudioSourcePreference.SAMSUNG_AUTO.name)
        val voipName = prefs.getString(KEY_VOIP_SOURCE, AudioSourcePreference.SAMSUNG_AUTO.name)
        return AppSettings(
            masterAutoRecordEnabled = prefs.getBoolean(KEY_MASTER_ENABLED, true),
            recordCellularCalls = prefs.getBoolean(KEY_RECORD_CELLULAR, true),
            recordLineCalls = prefs.getBoolean(KEY_RECORD_LINE, true),
            recordOtherVoipCalls = prefs.getBoolean(KEY_RECORD_OTHER_VOIP, false),
            cellularSource = parseEnum(cellularName, AudioSourcePreference.SAMSUNG_AUTO),
            voipSource = parseEnum(voipName, AudioSourcePreference.SAMSUNG_AUTO),
            gainBoostFactor = prefs.getFloat(KEY_GAIN_BOOST, 2.5f).coerceIn(1.0f, 5.0f),
            autoSpeakerphoneDuringCall = prefs.getBoolean(KEY_AUTO_SPEAKER, false),
            minDurationSeconds = prefs.getInt(KEY_MIN_DURATION, 2).coerceIn(0, 30),
            showRecordingNotification = prefs.getBoolean(KEY_SHOW_NOTIFICATION, true),
        )
    }

    private fun saveToPrefs(s: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_MASTER_ENABLED, s.masterAutoRecordEnabled)
            .putBoolean(KEY_RECORD_CELLULAR, s.recordCellularCalls)
            .putBoolean(KEY_RECORD_LINE, s.recordLineCalls)
            .putBoolean(KEY_RECORD_OTHER_VOIP, s.recordOtherVoipCalls)
            .putString(KEY_CELLULAR_SOURCE, s.cellularSource.name)
            .putString(KEY_VOIP_SOURCE, s.voipSource.name)
            .putFloat(KEY_GAIN_BOOST, s.gainBoostFactor)
            .putBoolean(KEY_AUTO_SPEAKER, s.autoSpeakerphoneDuringCall)
            .putInt(KEY_MIN_DURATION, s.minDurationSeconds)
            .putBoolean(KEY_SHOW_NOTIFICATION, s.showRecordingNotification)
            .apply()
    }

    private inline fun <reified T : Enum<T>> parseEnum(value: String?, fallback: T): T {
        if (value == null) return fallback
        return runCatching { enumValueOf<T>(value) }.getOrDefault(fallback)
    }

    private companion object {
        const val PREFS_NAME = "auto_call_recorder_prefs"
        const val KEY_MASTER_ENABLED = "master_enabled"
        const val KEY_RECORD_CELLULAR = "record_cellular"
        const val KEY_RECORD_LINE = "record_line"
        const val KEY_RECORD_OTHER_VOIP = "record_other_voip"
        const val KEY_CELLULAR_SOURCE = "cellular_source"
        const val KEY_VOIP_SOURCE = "voip_source"
        const val KEY_GAIN_BOOST = "gain_boost"
        const val KEY_AUTO_SPEAKER = "auto_speaker"
        const val KEY_MIN_DURATION = "min_duration"
        const val KEY_SHOW_NOTIFICATION = "show_notification"
    }
}
