package dev.lez.codecopier.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.lez.codecopier.clipboard.Clipboard
import dev.lez.codecopier.data.AppSettings

/** Handles the notification's Copy button. */
class CopyCodeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val code = intent.getStringExtra(EXTRA_CODE) ?: return
        Clipboard.copy(context, code, AppSettings(context).markSensitive)
        if (intent.getBooleanExtra(EXTRA_DISMISS, false)) CodeNotifier.cancel(context)
    }

    companion object {
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DISMISS = "dismiss"

        fun intent(context: Context, code: String, dismiss: Boolean): Intent =
            Intent(context, CopyCodeReceiver::class.java)
                .putExtra(EXTRA_CODE, code)
                .putExtra(EXTRA_DISMISS, dismiss)
    }
}
