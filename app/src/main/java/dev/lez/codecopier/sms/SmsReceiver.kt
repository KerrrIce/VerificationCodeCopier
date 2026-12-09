package dev.lez.codecopier.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

/**
 * Declared in the manifest, so Android starts the app for every incoming SMS,
 * even when it isn't running and after a reboot. No background service is needed.
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        // A long text arrives as several parts in one broadcast.
        parts.filterNotNull()
            .groupBy { it.displayOriginatingAddress.orEmpty() }
            .forEach { (sender, messages) ->
                CodeHandler.handleSms(context, sender, messages.joinToString("") { it.displayMessageBody.orEmpty() })
            }
    }
}
