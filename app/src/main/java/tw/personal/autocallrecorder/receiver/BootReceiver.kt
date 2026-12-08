package tw.personal.autocallrecorder.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import tw.personal.autocallrecorder.AutoCallRecorderApp

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            // Accessing coordinator ensures Application & orphaned staging recovery run on boot.
            // Never launch microphone FGS on boot per Android 14/15/16 restrictions.
            (context.applicationContext as AutoCallRecorderApp).coordinator
        }
    }
}
