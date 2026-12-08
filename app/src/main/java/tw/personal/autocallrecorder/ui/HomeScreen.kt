package tw.personal.autocallrecorder.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tw.personal.autocallrecorder.R
import tw.personal.autocallrecorder.audio.RecordingPlayer
import tw.personal.autocallrecorder.data.ActiveRecordingState
import tw.personal.autocallrecorder.data.CallDirection
import tw.personal.autocallrecorder.data.CallType
import tw.personal.autocallrecorder.data.RecordingEntity
import tw.personal.autocallrecorder.data.RecordingFilter
import tw.personal.autocallrecorder.data.SetupStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: MainViewModel.HomeUiState,
    onOpenSettings: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenAppDetails: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenNotificationListener: () -> Unit,
    onRequestIgnoreBattery: () -> Unit,
    onToggleCellular: (Boolean) -> Unit,
    onToggleLine: (Boolean) -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterSelect: (RecordingFilter) -> Unit,
    onTogglePlay: (RecordingEntity) -> Unit,
    onToggleStar: (Long) -> Unit,
    onShare: (RecordingEntity) -> Unit,
    onEditMetadata: (Long, String, String, String) -> Unit,
    onDelete: (RecordingEntity) -> Unit,
    onSeek: (Int) -> Unit,
    onCycleSpeed: () -> Unit,
    onDismissPlayer: () -> Unit,
) {
    var editingItem by remember { mutableStateOf<RecordingEntity?>(null) }
    var deletingItem by remember { mutableStateOf<RecordingEntity?>(null) }
    var setupExpanded by remember(uiState.setupStatus.isReadyForAutoRecord) {
        mutableStateOf(!uiState.setupStatus.isReadyForAutoRecord)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Gemini錄音", fontWeight = FontWeight.Bold)
                        StatusSubtitle(
                            active = uiState.activeRecording,
                            setup = uiState.setupStatus,
                            masterEnabled = uiState.settings.masterAutoRecordEnabled,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings),
                            contentDescription = "設定",
                        )
                    }
                },
            )
        },
        bottomBar = {
            val current = uiState.playback.currentRecording
            if (current != null) {
                MiniPlayerBar(
                    playback = uiState.playback,
                    onTogglePlay = { onTogglePlay(current) },
                    onSeek = onSeek,
                    onCycleSpeed = onCycleSpeed,
                    onDismiss = onDismissPlayer,
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.activeRecording.isRecording) {
                item(key = "active_banner") {
                    ActiveRecordingBanner(uiState.activeRecording)
                }
            }

            item(key = "setup_card") {
                SetupChecklistCard(
                    status = uiState.setupStatus,
                    expanded = setupExpanded,
                    onToggleExpand = { setupExpanded = !setupExpanded },
                    onRequestPermissions = onRequestPermissions,
                    onOpenAppDetails = onOpenAppDetails,
                    onOpenAccessibility = onOpenAccessibility,
                    onOpenNotificationListener = onOpenNotificationListener,
                    onRequestIgnoreBattery = onRequestIgnoreBattery,
                )
            }

            item(key = "quick_toggles") {
                QuickTogglesCard(
                    masterEnabled = uiState.settings.masterAutoRecordEnabled,
                    cellularEnabled = uiState.settings.recordCellularCalls,
                    lineEnabled = uiState.settings.recordLineCalls,
                    onToggleCellular = onToggleCellular,
                    onToggleLine = onToggleLine,
                )
            }

            item(key = "search_filter") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("搜尋聯絡人、號碼或備註") },
                        leadingIcon = {
                            Icon(painterResource(R.drawable.ic_search), contentDescription = null)
                        },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(painterResource(R.drawable.ic_close), contentDescription = "清除")
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(RecordingFilter.entries) { filter ->
                            FilterChip(
                                selected = uiState.filter == filter,
                                onClick = { onFilterSelect(filter) },
                                label = { Text(filter.labelZh) },
                            )
                        }
                    }
                }
            }

            if (uiState.recordings.isEmpty()) {
                item(key = "empty") {
                    EmptyRecordingsCard(
                        totalCount = uiState.totalCount,
                        isReady = uiState.setupStatus.isReadyForAutoRecord,
                    )
                }
            } else {
                items(uiState.recordings, key = { it.id }) { item ->
                    val isThisPlaying = uiState.playback.currentRecording?.id == item.id &&
                        uiState.playback.isPlaying
                    RecordingItemCard(
                        item = item,
                        isPlaying = isThisPlaying,
                        onTogglePlay = { onTogglePlay(item) },
                        onToggleStar = { onToggleStar(item.id) },
                        onShare = { onShare(item) },
                        onEdit = { editingItem = item },
                        onDelete = { deletingItem = item },
                    )
                }
            }
        }
    }

    editingItem?.let { target ->
        EditRecordingDialog(
            entity = target,
            onDismiss = { editingItem = null },
            onSave = { name, number, note ->
                onEditMetadata(target.id, name, number, note)
                editingItem = null
            },
        )
    }

    deletingItem?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingItem = null },
            title = { Text("刪除錄音檔") },
            text = {
                Text("確定要刪除「${target.contactName.ifBlank { target.fileName }}」嗎？檔案也會從本機儲存空間移除。")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete(target)
                        deletingItem = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("刪除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingItem = null }) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun StatusSubtitle(
    active: ActiveRecordingState,
    setup: SetupStatus,
    masterEnabled: Boolean,
) {
    val (label, color) = when {
        active.isRecording -> "錄音中 • ${active.callType.labelZh}" to Color(0xFFD32F2F)
        !masterEnabled -> "已暫停自動錄音" to MaterialTheme.colorScheme.onSurfaceVariant
        setup.isReadyForAutoRecord -> "自動待命中 • 撥出/接聽免按鍵" to Color(0xFF1B7F5A)
        else -> "待完成一次設定 (${setup.completedStepCount}/4)" to Color(0xFFC77700)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
private fun ActiveRecordingBanner(active: ActiveRecordingState) {
    var elapsedSec by remember(active.startedAtMillis) { mutableLongStateOf(0L) }
    LaunchedEffect(active.startedAtMillis) {
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - active.startedAtMillis) / 1000L).coerceAtLeast(0L)
            delay(500L)
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE)),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_mic),
                        contentDescription = null,
                        tint = Color(0xFFC62828),
                    )
                    Column {
                        Text(
                            text = "正在自動錄製 ${active.callType.labelZh}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF7F0000),
                        )
                        val meta = buildString {
                            if (active.contactName.isNotBlank()) append("${active.contactName} • ")
                            append("通道：${active.activeSourceLabel}")
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF8E2424),
                        )
                    }
                }
                Text(
                    text = formatDuration(elapsedSec * 1000L),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFC62828),
                )
            }
            LinearProgressIndicator(
                progress = { active.amplitude.coerceIn(0.05f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = Color(0xFFD32F2F),
                trackColor = Color(0xFFFFCDD2),
            )
        }
    }
}

@Composable
private fun SetupChecklistCard(
    status: SetupStatus,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenAppDetails: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenNotificationListener: () -> Unit,
    onRequestIgnoreBattery: () -> Unit,
) {
    val isReady = status.isReadyForAutoRecord
    val containerColor = if (isReady) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        painter = painterResource(
                            if (isReady) R.drawable.ic_check_circle else R.drawable.ic_warning,
                        ),
                        contentDescription = null,
                        tint = if (isReady) Color(0xFF1B7F5A) else Color(0xFFC77700),
                    )
                    Column {
                        Text(
                            text = if (isReady) {
                                "一次設定已完成，可永久自動錄音"
                            } else {
                                "三星手機一次設定精靈（${status.completedStepCount}/4）"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (isReady) {
                                "撥出與接聽一般電話、LINE 語音皆自動錄音（點此展開檢查）"
                            } else {
                                "完成這 4 步後，以後通話不必再按任何按鍵"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = if (expanded) "收合" else "展開",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider()
                    SetupStepRow(
                        done = status.corePermissionsGranted,
                        title = "1. 允許麥克風、電話與通知權限",
                        subtitle = "用於自動偵測來去電、顯示聯絡人名稱與錄音收音",
                        actionLabel = "立即授權",
                        onAction = onRequestPermissions,
                    )
                    if (!status.accessibilityEnabled) {
                        SetupStepRow(
                            done = false,
                            title = "2. 若三星擋住無障礙開關（受限制設定）",
                            subtitle = "Android 13+ 側載 APK 需先點進「應用程式資訊」→ 右上角 ⋮ → 允許受限制的設定",
                            actionLabel = "App 資訊",
                            onAction = onOpenAppDetails,
                        )
                    }
                    SetupStepRow(
                        done = status.accessibilityEnabled,
                        title = "${if (status.accessibilityEnabled) "2" else "3"}. 開啟「Gemini錄音 輔助服務」（無障礙）",
                        subtitle = "關鍵步驟：讓三星允許背景通話錄音，並自動偵測 LINE 語音畫面（免按任何錄音鍵）",
                        actionLabel = "前往無障礙",
                        onAction = onOpenAccessibility,
                    )
                    SetupStepRow(
                        done = status.notificationListenerEnabled,
                        title = "${if (status.accessibilityEnabled) "3" else "4"}. 開啟通知存取（勾選「Gemini錄音 通知偵測」）",
                        subtitle = "即時辨識 LINE 語音來電與去電對方名稱（不會讀取一般聊天訊息）",
                        actionLabel = "前往通知存取",
                        onAction = onOpenNotificationListener,
                    )
                    SetupStepRow(
                        done = status.batteryOptimizationIgnored,
                        title = "${if (status.accessibilityEnabled) "4" else "5"}. 電池用量設為「不受限制」",
                        subtitle = "防止三星 One UI 在關螢幕待命時休眠本 App",
                        actionLabel = "設為不受限制",
                        onAction = onRequestIgnoreBattery,
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupStepRow(
    done: Boolean,
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            painter = painterResource(if (done) R.drawable.ic_check_circle else R.drawable.ic_warning),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = if (done) Color(0xFF1B7F5A) else Color(0xFFC77700),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!done) {
            OutlinedButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelSmall)
            }
        } else {
            Text("已完成", style = MaterialTheme.typography.labelMedium, color = Color(0xFF1B7F5A))
        }
    }
}

@Composable
private fun QuickTogglesCard(
    masterEnabled: Boolean,
    cellularEnabled: Boolean,
    lineEnabled: Boolean,
    onToggleCellular: (Boolean) -> Unit,
    onToggleLine: (Boolean) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_phone),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text("一般通話", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Switch(
                    checked = masterEnabled && cellularEnabled,
                    onCheckedChange = onToggleCellular,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_chat),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = Color(0xFF06C755),
                )
                Text("LINE 語音", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Switch(
                    checked = masterEnabled && lineEnabled,
                    onCheckedChange = onToggleLine,
                )
            }
        }
    }
}

@Composable
private fun EmptyRecordingsCard(totalCount: Int, isReady: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_mic),
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = if (totalCount == 0) "尚無錄音紀錄" else "沒有符合篩選條件的錄音",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (isReady) {
                    "設定已就緒！下次撥出或接聽電話、LINE 語音時會自動開始與結束錄音，檔案也會出現在這裡。"
                } else {
                    "請先完成上方一次設定，設定好後可到右上角「設定 → 執行 3 秒測試」驗證麥克風。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecordingItemCard(
    item: RecordingEntity,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    onToggleStar: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val badgeColor = when (item.callType) {
        CallType.CELLULAR -> MaterialTheme.colorScheme.primary
        CallType.LINE -> Color(0xFF06C755)
        CallType.OTHER_VOIP -> Color(0xFF6A5ACD)
        CallType.SELF_TEST -> Color(0xFF795548)
    }
    val typeIcon = when (item.callType) {
        CallType.CELLULAR -> R.drawable.ic_phone
        CallType.LINE, CallType.OTHER_VOIP -> R.drawable.ic_chat
        CallType.SELF_TEST -> R.drawable.ic_mic
    }
    val titleText = item.contactName.ifBlank { item.phoneNumber }.ifBlank { "未知聯絡人" }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(badgeColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(typeIcon),
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            color = badgeColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = "${item.callType.labelZh}・${item.direction.labelZh}",
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }

                    val subLine = buildString {
                        append(formatTimestamp(item.startedAtMillis))
                        append(" • ")
                        append(formatDuration(item.durationMs))
                        if (item.fileSizeBytes > 0L) {
                            append(" • ")
                            append(formatSize(item.fileSizeBytes))
                        }
                    }
                    Text(
                        text = subLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (item.phoneNumber.isNotBlank() && item.phoneNumber != titleText) {
                        Text(
                            text = "${item.phoneNumber} • ${item.audioSourceLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = "收音通道：${item.audioSourceLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                IconButton(onClick = onToggleStar) {
                    Icon(
                        painter = painterResource(
                            if (item.starred) R.drawable.ic_star else R.drawable.ic_star_outline,
                        ),
                        contentDescription = "星號",
                        tint = if (item.starred) Color(0xFFE6A100) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (item.note.isNotBlank()) {
                Text(
                    text = "備註：${item.note}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onTogglePlay,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Icon(
                        painter = painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isPlaying) "暫停" else "播放")
                }

                Row {
                    IconButton(onClick = onShare) {
                        Icon(painterResource(R.drawable.ic_share), contentDescription = "分享")
                    }
                    IconButton(onClick = onEdit) {
                        Icon(painterResource(R.drawable.ic_edit), contentDescription = "編輯備註")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            painterResource(R.drawable.ic_delete),
                            contentDescription = "刪除",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerBar(
    playback: RecordingPlayer.PlaybackState,
    onTogglePlay: () -> Unit,
    onSeek: (Int) -> Unit,
    onCycleSpeed: () -> Unit,
    onDismiss: () -> Unit,
) {
    val recording = playback.currentRecording ?: return
    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onTogglePlay) {
                    Icon(
                        painter = painterResource(
                            if (playback.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                        ),
                        contentDescription = "播放或暫停",
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = recording.contactName.ifBlank { recording.fileName },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!playback.errorMessage.isNullOrBlank()) {
                        Text(
                            text = playback.errorMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Text(
                            text = "${formatDuration(playback.positionMs.toLong())} / ${formatDuration(playback.durationMs.toLong())}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(onClick = onCycleSpeed) {
                    Text("${playback.speed}x")
                }
                IconButton(onClick = onDismiss) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "關閉播放器")
                }
            }
            if (playback.durationMs > 0) {
                Slider(
                    value = playback.positionMs.toFloat().coerceIn(0f, playback.durationMs.toFloat()),
                    onValueChange = { onSeek(it.toInt()) },
                    valueRange = 0f..playback.durationMs.toFloat(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun EditRecordingDialog(
    entity: RecordingEntity,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var name by remember { mutableStateOf(entity.contactName) }
    var number by remember { mutableStateOf(entity.phoneNumber) }
    var note by remember { mutableStateOf(entity.note) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("編輯通話資訊") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("聯絡人名稱") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = number,
                    onValueChange = { number = it },
                    label = { Text("電話號碼") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("備註") },
                    maxLines = 3,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name, number, note) }) {
                Text("儲存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

private fun formatTimestamp(ms: Long): String {
    val fmt = SimpleDateFormat("MM/dd HH:mm", Locale.TAIWAN)
    return fmt.format(Date(ms))
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

private fun formatSize(bytes: Long): String {
    val kb = bytes / 1024.0
    return if (kb >= 1024.0) {
        String.format(Locale.US, "%.1f MB", kb / 1024.0)
    } else {
        String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
}
