package tw.personal.autocallrecorder.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import tw.personal.autocallrecorder.AutoCallRecorderApp
import tw.personal.autocallrecorder.core.CallDetectionStateMachine

class PhoneStateReceiver : BroadcastReceiver() {

    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER).orEmpty()

        val mapped = when (stateStr) {
            TelephonyManager.EXTRA_STATE_RINGING -> CallDetectionStateMachine.CellularState.RINGING
            TelephonyManager.EXTRA_STATE_OFFHOOK -> CallDetectionStateMachine.CellularState.OFFHOOK
            TelephonyManager.EXTRA_STATE_IDLE -> CallDetectionStateMachine.CellularState.IDLE
            else -> return
        }

        val coordinator = (context.applicationContext as AutoCallRecorderApp).coordinator
        coordinator.onCellularStateChanged(mapped, number)
    }
}
