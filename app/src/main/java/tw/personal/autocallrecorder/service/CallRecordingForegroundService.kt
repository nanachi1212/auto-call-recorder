package tw.personal.autocallrecorder.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import tw.personal.autocallrecorder.MainActivity
import tw.personal.autocallrecorder.R

class CallRecordingForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        val callType = intent?.getStringExtra(EXTRA_CALL_TYPE).orEmpty().ifBlank { "通話" }
        val peerName = intent?.getStringExtra(EXTRA_PEER_NAME).orEmpty()
        val notification = buildNotification(callType, peerName)

        val started = runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
            true
        }.getOrDefault(false)

        if (!started) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Gemini錄音狀態",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "通話進行中顯示靜音錄音狀態通知"
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(callType: String, peerName: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val content = if (peerName.isNotBlank()) {
            "正在錄製 $callType（$peerName）"
        } else {
            "正在自動錄製 $callType"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Gemini錄音 錄音中")
            .setContentText(content)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "recording_active"
        const val NOTIFICATION_ID = 4101
        const val ACTION_START = "tw.personal.autocallrecorder.ACTION_START_FGS"
        const val ACTION_STOP = "tw.personal.autocallrecorder.ACTION_STOP_FGS"
        const val EXTRA_CALL_TYPE = "extra_call_type"
        const val EXTRA_PEER_NAME = "extra_peer_name"
    }
}
