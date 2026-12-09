package dev.lez.codecopier.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.lez.codecopier.core.ExtractorConfig
import dev.lez.codecopier.core.SenderRule
import org.json.JSONArray
import org.json.JSONObject

data class HistoryEntry(val time: Long, val sender: String, val code: String, val copied: Boolean)

data class LastSms(val time: Long, val sender: String, val outcome: String)

/** Settings, recent codes and diagnostics, kept in SharedPreferences so the SMS receiver can read them synchronously. */
class AppSettings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        set(value) = prefs.edit { putBoolean(KEY_ENABLED, value) }

    /** Hides the code in Android's clipboard preview. Some keyboards may then skip it as a suggestion. */
    var markSensitive: Boolean
        get() = prefs.getBoolean(KEY_SENSITIVE, true)
        set(value) = prefs.edit { putBoolean(KEY_SENSITIVE, value) }

    var keywordsText: String
        get() = prefs.getString(KEY_KEYWORDS, null) ?: DEFAULT_KEYWORDS_TEXT
        set(value) = prefs.edit { putString(KEY_KEYWORDS, value) }

    var blockedSendersText: String
        get() = prefs.getString(KEY_BLOCKED, null).orEmpty()
        set(value) = prefs.edit { putString(KEY_BLOCKED, value) }

    var senderRulesText: String
        get() = prefs.getString(KEY_RULES, null).orEmpty()
        set(value) = prefs.edit { putString(KEY_RULES, value) }

    fun extractorConfig() = ExtractorConfig(
        keywords = keywordsText.nonBlankLines(),
        blockedSenders = blockedSendersText.nonBlankLines(),
        senderRules = SenderRule.parse(senderRulesText).rules,
    )

    val lastSms: LastSms?
        get() {
            val time = prefs.getLong(KEY_LAST_SMS_TIME, 0)
            if (time == 0L) return null
            return LastSms(time, prefs.getString(KEY_LAST_SMS_SENDER, null).orEmpty(), prefs.getString(KEY_LAST_SMS_OUTCOME, null).orEmpty())
        }

    fun recordSms(time: Long, sender: String, outcome: String) = prefs.edit {
        putLong(KEY_LAST_SMS_TIME, time)
        putString(KEY_LAST_SMS_SENDER, sender)
        putString(KEY_LAST_SMS_OUTCOME, outcome)
    }

    val history: List<HistoryEntry>
        get() {
            val array = JSONArray(prefs.getString(KEY_HISTORY, null) ?: return emptyList())
            return (0 until array.length()).map { i ->
                val item = array.getJSONObject(i)
                HistoryEntry(item.getLong("time"), item.getString("sender"), item.getString("code"), item.getBoolean("copied"))
            }
        }

    fun addToHistory(entry: HistoryEntry) {
        val entries = (listOf(entry) + history).take(MAX_HISTORY)
        val array = JSONArray()
        entries.forEach {
            array.put(JSONObject().put("time", it.time).put("sender", it.sender).put("code", it.code).put("copied", it.copied))
        }
        prefs.edit { putString(KEY_HISTORY, array.toString()) }
    }

    fun clearHistory() = prefs.edit { remove(KEY_HISTORY) }

    /** Carriers sometimes deliver the same text twice; don't copy and notify twice. */
    fun isRecentDuplicate(code: String, now: Long): Boolean =
        prefs.getString(KEY_LAST_COPIED_CODE, null) == code && now - prefs.getLong(KEY_LAST_COPIED_TIME, 0) < DUPLICATE_WINDOW_MS

    fun markCopied(code: String, now: Long) = prefs.edit {
        putString(KEY_LAST_COPIED_CODE, code)
        putLong(KEY_LAST_COPIED_TIME, now)
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    companion object {
        val DEFAULT_KEYWORDS_TEXT = ExtractorConfig.DEFAULT_KEYWORDS.joinToString("\n")

        private const val MAX_HISTORY = 20
        private const val DUPLICATE_WINDOW_MS = 60_000L

        private const val KEY_ENABLED = "enabled"
        private const val KEY_SENSITIVE = "mark_sensitive"
        private const val KEY_KEYWORDS = "keywords"
        private const val KEY_BLOCKED = "blocked_senders"
        private const val KEY_RULES = "sender_rules"
        private const val KEY_LAST_SMS_TIME = "last_sms_time"
        private const val KEY_LAST_SMS_SENDER = "last_sms_sender"
        private const val KEY_LAST_SMS_OUTCOME = "last_sms_outcome"
        private const val KEY_HISTORY = "history"
        private const val KEY_LAST_COPIED_CODE = "last_copied_code"
        private const val KEY_LAST_COPIED_TIME = "last_copied_time"

        private fun String.nonBlankLines() = lines().map { it.trim() }.filter { it.isNotEmpty() }
    }
}
