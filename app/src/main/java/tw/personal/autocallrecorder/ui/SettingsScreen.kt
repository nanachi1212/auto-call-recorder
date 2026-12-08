package tw.personal.autocallrecorder.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tw.personal.autocallrecorder.R
import tw.personal.autocallrecorder.data.AppSettings
import tw.personal.autocallrecorder.data.AudioSourcePreference
import tw.personal.autocallrecorder.data.SelfTestResult
import tw.personal.autocallrecorder.data.SetupStatus
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    setupStatus: SetupStatus,
    selfTest: SelfTestResult,
    onBack: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRunSelfTest: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("錄音設定與三星適配", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), contentDescription = "返回")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "auto_toggles") {
                SectionCard("自動錄音範圍") {
                    SwitchRow(
                        title = "總開關（自動偵測並錄音）",
                        subtitle = "開啟後所有撥出與接聽通話都會自動錄音，不需按任何鍵",
                        checked = settings.masterAutoRecordEnabled,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(masterAutoRecordEnabled = v) } },
                    )
                    HorizontalDivider()
                    SwitchRow(
                        title = "一般行動通話（SIM / VoLTE）",
                        subtitle = "撥出與接聽一般手機號碼時自動錄音",
                        checked = settings.recordCellularCalls,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(recordCellularCalls = v) } },
                    )
                    HorizontalDivider()
                    SwitchRow(
                        title = "LINE 語音通話",
                        subtitle = "自動分辨 LINE 語音通話與一般訊息，通話開始即錄音",
                        checked = settings.recordLineCalls,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(recordLineCalls = v) } },
                    )
                    HorizontalDivider()
                    SwitchRow(
                        title = "其他通訊軟體通話（試驗）",
                        subtitle = "WhatsApp、Messenger、Telegram、Discord、Teams",
                        checked = settings.recordOtherVoipCalls,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(recordOtherVoipCalls = v) } },
                    )
                }
            }

            item(key = "gain_and_behavior") {
                SectionCard("三星音訊調校與增益") {
                    Text(
                        text = "遠端聲音增益倍率：${String.format("%.1fx", settings.gainBoostFactor)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "非 Root 手機對方聽筒漏音較小時，自動放大微弱人聲並防止破音（建議 2.0x–3.0x）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = settings.gainBoostFactor,
                        onValueChange = { v ->
                            val stepped = (v * 2f).roundToInt() / 2f
                            onUpdateSettings { it.copy(gainBoostFactor = stepped) }
                        },
                        valueRange = 1.0f..5.0f,
                        steps = 7,
                    )
                    HorizontalDivider()
                    SwitchRow(
                        title = "通話時自動開啟擴音（選擇性）",
                        subtitle = "若未開啟擴音仍錄不到對方聲音，可啟用此項；通話結束後自動還原",
                        checked = settings.autoSpeakerphoneDuringCall,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(autoSpeakerphoneDuringCall = v) } },
                    )
                    HorizontalDivider()
                    SwitchRow(
                        title = "錄音時顯示靜音狀態通知",
                        subtitle = "符合 Android 14/15/16 背景錄音規範，維持穩定不中斷",
                        checked = settings.showRecordingNotification,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(showRecordingNotification = v) } },
                    )
                    HorizontalDivider()
                    Text(
                        text = "最短保留秒數：${settings.minDurationSeconds} 秒",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "低於此秒數的誤觸或秒掛電話將自動丟棄，避免垃圾檔。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = settings.minDurationSeconds.toFloat(),
                        onValueChange = { v -> onUpdateSettings { it.copy(minDurationSeconds = v.roundToInt()) } },
                        valueRange = 0f..10f,
                        steps = 9,
                    )
                }
            }

            item(key = "cellular_source") {
                SectionCard("一般通話收音通道") {
                    AudioSourceSelector(
                        selected = settings.cellularSource,
                        onSelect = { src -> onUpdateSettings { it.copy(cellularSource = src) } },
                    )
                }
            }

            item(key = "voip_source") {
                SectionCard("LINE 語音收音通道") {
                    AudioSourceSelector(
                        selected = settings.voipSource,
                        onSelect = { src -> onUpdateSettings { it.copy(voipSource = src) } },
                    )
                }
            }

            item(key = "self_test") {
                SectionCard("儲存位置與 3 秒麥克風自我測試") {
                    Text(
                        text = "目前裝置：${setupStatus.deviceModel.ifBlank { "Android" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "錄音儲存資料夾：內部儲存空間 / Recordings / Gemini錄音（格式 .m4a）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onRunSelfTest,
                        enabled = !selfTest.running,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (selfTest.running) "測試錄音中 (3 秒)..." else "執行 3 秒錄音自我測試")
                    }
                    if (selfTest.message.isNotBlank()) {
                        val msgColor = when (selfTest.passed) {
                            true -> Color(0xFF1B7F5A)
                            false -> MaterialTheme.colorScheme.error
                            null -> MaterialTheme.colorScheme.primary
                        }
                        Text(
                            text = selfTest.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = msgColor,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            item(key = "samsung_guide") {
                SectionCard("Samsung S23U / S26U 重要適配說明") {
                    val notes = listOf(
                        "• 完全免費、離線本機錄音、永久使用：一般電話與 LINE 語音通話均由 Gemini錄音 在背景全自動錄製，不需手動點按 LINE 內建錄音或任何按鍵。",
                        "• 台灣三星機種（S23U / S26U）建議先在「設定 → 安全性與隱私權」暫時確認『自動封鎖程式』設定，才能順利安裝個人 APK。",
                        "• Android 13–16 安裝本機 APK 後，無障礙開關若呈灰色無法開啟：請到「應用程式資訊 → 右上角 ⋮ → 允許受限制的設定」，即可開啟無障礙服務。",
                        "• 由於 Android 原生安全限制，非 Root 裝置使用「藍牙耳機」通話時，系統會封鎖通話雙方下行音訊，建議重要通話改用手機聽筒或擴音。",
                        "• 台灣版三星（BRI）原廠電話 App 若有內建『通話錄音』，兩者可並存；若需將來電/LINE 統一整理在這裡，可安心保持 Gemini錄音 開啟。",
                    )
                    notes.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AudioSourceSelector(
    selected: AudioSourcePreference,
    onSelect: (AudioSourcePreference) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AudioSourcePreference.entries.forEach { pref ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(pref) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RadioButton(
                    selected = selected == pref,
                    onClick = { onSelect(pref) },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pref.labelZh,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = pref.descriptionZh,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
