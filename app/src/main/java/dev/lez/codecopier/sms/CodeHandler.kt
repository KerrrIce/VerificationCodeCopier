package dev.lez.codecopier.sms

import android.content.Context
import dev.lez.codecopier.clipboard.Clipboard
import dev.lez.codecopier.core.CodeExtractor
import dev.lez.codecopier.core.Confidence
import dev.lez.codecopier.data.AppSettings
import dev.lez.codecopier.data.HistoryEntry
import dev.lez.codecopier.notify.CodeNotifier

object CodeHandler {

    fun handleSms(context: Context, sender: String, body: String) {
        val settings = AppSettings(context)
        val now = System.currentTimeMillis()
        val outcome = process(context, settings, sender, body, now)
        // Recorded for every text so the app can show that texts are reaching it.
        settings.recordSms(now, sender, outcome)
    }

    private fun process(context: Context, settings: AppSettings, sender: String, body: String, now: Long): String {
        if (!settings.enabled) return "Paused, nothing copied"

        val result = CodeExtractor(settings.extractorConfig()).extract(body, sender)
        val code = result.code ?: return result.summary

        return when (result.confidence) {
            Confidence.HIGH -> {
                if (settings.isRecentDuplicate(code, now)) return "Same code as a moment ago, skipped"
                Clipboard.copy(context, code, settings.markSensitive)
                settings.markCopied(code, now)
                settings.addToHistory(HistoryEntry(now, sender, code, copied = true))
                CodeNotifier.showCopied(context, code, sender)
                "Copied $code"
            }
            Confidence.LOW -> {
                settings.addToHistory(HistoryEntry(now, sender, code, copied = false))
                CodeNotifier.showPossible(context, code, sender)
                "Offered $code in a notification: ${result.summary}"
            }
            Confidence.NONE -> result.summary
        }
    }
}
