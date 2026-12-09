package dev.lez.codecopier.notify

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.lez.codecopier.R
import dev.lez.codecopier.ui.MainActivity

object CodeNotifier {

    private const val CHANNEL_ID = "codes"
    private const val NOTIFICATION_ID = 1
    private const val TIMEOUT_MS = 10 * 60_000L

    fun showCopied(context: Context, code: String, sender: String) = show(
        context, code,
        title = "Code $code copied",
        text = "From $sender",
        actionLabel = "Copy again",
        dismissOnCopy = false,
    )

    fun showPossible(context: Context, code: String, sender: String) = show(
        context, code,
        title = "Possible code: $code",
        text = "From $sender. Tap Copy if it's right.",
        actionLabel = "Copy",
        dismissOnCopy = true,
    )

    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

    private fun show(context: Context, code: String, title: String, text: String, actionLabel: String, dismissOnCopy: Boolean) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = NotificationManagerCompat.from(context)
        // Low importance: the messaging app already makes a sound for the same text.
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName("Verification codes")
                .build(),
        )

        val openApp = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val copy = PendingIntent.getBroadcast(
            context, 0, CopyCodeReceiver.intent(context, code, dismissOnCopy),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Shown on the lock screen instead of the code.
        val publicVersion = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_code)
            .setContentTitle("Verification code")
            .build()

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_code)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .addAction(0, actionLabel, copy)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setTimeoutAfter(TIMEOUT_MS)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }
}
