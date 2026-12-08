package tw.personal.autocallrecorder

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import tw.personal.autocallrecorder.core.SetupStatusChecker
import tw.personal.autocallrecorder.data.RecordingEntity
import tw.personal.autocallrecorder.service.CallRecorderAccessibilityService
import tw.personal.autocallrecorder.ui.HomeScreen
import tw.personal.autocallrecorder.ui.MainViewModel
import tw.personal.autocallrecorder.ui.SettingsScreen
import tw.personal.autocallrecorder.ui.theme.AutoCallRecorderTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.refreshSetupStatus()
        CallRecorderAccessibilityService.refreshPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            AutoCallRecorderTheme {
                val homeState by viewModel.homeState.collectAsState()
                val selfTest by viewModel.selfTestResult.collectAsState()
                var showSettings by rememberSaveable { mutableStateOf(false) }

                if (showSettings) {
                    SettingsScreen(
                        settings = homeState.settings,
                        setupStatus = homeState.setupStatus,
                        selfTest = selfTest,
                        onBack = { showSettings = false },
                        onUpdateSettings = viewModel::updateSettings,
                        onRunSelfTest = viewModel::runSelfTest,
                    )
                } else {
                    HomeScreen(
                        uiState = homeState,
                        onOpenSettings = { showSettings = true },
                        onRequestPermissions = {
                            permissionLauncher.launch(SetupStatusChecker.requiredRuntimePermissions())
                        },
                        onOpenAppDetails = {
                            launchSettingsSafe(SetupStatusChecker.buildAppDetailsIntent(this))
                        },
                        onOpenAccessibility = {
                            launchSettingsSafe(SetupStatusChecker.buildAccessibilitySettingsIntent())
                        },
                        onOpenNotificationListener = {
                            launchSettingsSafe(SetupStatusChecker.buildNotificationListenerSettingsIntent())
                        },
                        onRequestIgnoreBattery = {
                            val opened = launchSettingsSafe(
                                SetupStatusChecker.buildIgnoreBatteryOptimizationIntent(this),
                            )
                            if (!opened) {
                                launchSettingsSafe(SetupStatusChecker.buildBatteryOptimizationListIntent())
                            }
                        },
                        onToggleCellular = { enabled ->
                            viewModel.updateSettings {
                                it.copy(
                                    masterAutoRecordEnabled = if (enabled) true else it.masterAutoRecordEnabled,
                                    recordCellularCalls = enabled,
                                )
                            }
                        },
                        onToggleLine = { enabled ->
                            viewModel.updateSettings {
                                it.copy(
                                    masterAutoRecordEnabled = if (enabled) true else it.masterAutoRecordEnabled,
                                    recordLineCalls = enabled,
                                )
                            }
                        },
                        onSearchChange = viewModel::setSearchQuery,
                        onFilterSelect = viewModel::setFilter,
                        onTogglePlay = viewModel::togglePlay,
                        onToggleStar = viewModel::toggleStar,
                        onShare = ::shareRecording,
                        onEditMetadata = viewModel::updateMetadata,
                        onDelete = viewModel::deleteRecording,
                        onSeek = viewModel::seekTo,
                        onCycleSpeed = viewModel::cyclePlaybackSpeed,
                        onDismissPlayer = viewModel::dismissPlayer,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSetupStatus()
        CallRecorderAccessibilityService.refreshPermissions()
    }

    private fun launchSettingsSafe(intent: Intent): Boolean {
        return runCatching {
            startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun shareRecording(entity: RecordingEntity) {
        val shareUri: Uri? = when {
            entity.contentUri.isNotBlank() -> Uri.parse(entity.contentUri)
            entity.localFilePath.isNotBlank() -> {
                val file = File(entity.localFilePath)
                if (file.exists()) {
                    FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
                } else {
                    null
                }
            }
            else -> null
        } ?: return

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mp4"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_SUBJECT, entity.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            startActivity(Intent.createChooser(intent, "分享通話錄音"))
        }
    }
}
