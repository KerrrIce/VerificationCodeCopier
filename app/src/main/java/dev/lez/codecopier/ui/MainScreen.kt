package dev.lez.codecopier.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.lez.codecopier.clipboard.Clipboard
import dev.lez.codecopier.core.CodeExtractor
import dev.lez.codecopier.core.Confidence
import dev.lez.codecopier.core.Extraction
import dev.lez.codecopier.core.SenderRule
import dev.lez.codecopier.data.AppSettings
import java.text.DateFormat

@Composable
fun MainScreen(sharedText: String?, onSharedTextUsed: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    val version = settings.changeCount()
    val scroll = rememberScrollState()
    var testCardTop by remember { mutableIntStateOf(0) }
    var testMessage by rememberSaveable { mutableStateOf("") }
    var testSender by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(sharedText) {
        if (sharedText == null) return@LaunchedEffect
        testMessage = sharedText
        testSender = ""
        withFrameNanos { } // Let the test card lay out before scrolling to it.
        scroll.animateScrollTo(testCardTop)
        onSharedTextUsed()
    }

    Scaffold { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(scroll)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Code Copier", style = MaterialTheme.typography.headlineMedium)
            SetupCard()
            StatusCard(settings, version)
            TestCard(
                settings, version,
                message = testMessage, onMessageChange = { testMessage = it },
                sender = testSender, onSenderChange = { testSender = it },
                modifier = Modifier.onGloballyPositioned { testCardTop = it.positionInParent().y.toInt() },
            )
            HistoryCard(settings, version)
            SettingsCard(settings, version)
        }
    }
}

/** Increments whenever a setting changes, so cards re-read what they show. */
@Composable
private fun AppSettings.changeCount(): Int {
    var count by remember { mutableIntStateOf(0) }
    DisposableEffect(this) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> count++ }
        registerListener(listener)
        onDispose { unregisterListener(listener) }
    }
    return count
}

private data class SetupState(val sms: Boolean, val notifications: Boolean, val battery: Boolean, val keepWhenUnused: Boolean) {
    val complete get() = sms && notifications && battery && keepWhenUnused

    companion object {
        fun read(context: Context): SetupState {
            fun granted(permission: String) =
                ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
            return SetupState(
                sms = granted(Manifest.permission.RECEIVE_SMS),
                notifications = granted(Manifest.permission.POST_NOTIFICATIONS),
                battery = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
                keepWhenUnused = context.packageManager.isAutoRevokeWhitelisted,
            )
        }
    }
}

@SuppressLint("BatteryLife") // Sideloaded personal app; Play policy doesn't apply.
@Composable
private fun SetupCard() {
    val context = LocalContext.current
    var state by remember { mutableStateOf(SetupState.read(context)) }
    LifecycleResumeEffect(Unit) {
        state = SetupState.read(context)
        onPauseOrDispose { }
    }
    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        state = SetupState.read(context)
    }
    val packageUri = Uri.fromParts("package", context.packageName, null)

    SectionCard(if (state.complete) "Setup ✓" else "Setup") {
        if (state.complete) {
            Hint("Everything is in place. Codes are copied as texts arrive, even when the app is closed.")
        } else {
            SetupRow("Receive SMS", "Lets the app see incoming texts.", state.sms) {
                requestPermission.launch(Manifest.permission.RECEIVE_SMS)
            }
            SetupRow("Notifications", "Tells you which code was copied.", state.notifications) {
                requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            SetupRow("Unrestricted battery", "Stops One UI from putting the app to sleep.", state.battery) {
                context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri))
            }
            SetupRow(
                "Keep permissions when unused",
                "Turn off \"Pause app activity if unused\", or Android removes the SMS permission after a few months.",
                state.keepWhenUnused,
            ) {
                context.startActivity(Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, packageUri))
            }
            TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)) }) {
                Text("Open app info")
            }
        }
    }
}

@Composable
private fun SetupRow(title: String, description: String, done: Boolean, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Hint(description)
        }
        if (done) {
            Text("✓", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 16.dp))
        } else {
            FilledTonalButton(onClick = onFix, modifier = Modifier.padding(start = 8.dp)) { Text("Allow") }
        }
    }
}

@Composable
private fun StatusCard(settings: AppSettings, version: Int) {
    val enabled = remember(version) { settings.enabled }
    val lastSms = remember(version) { settings.lastSms }
    SectionCard("Status") {
        SwitchRow(
            title = "Copy codes automatically",
            description = if (enabled) "On" else "Paused. Incoming texts are ignored.",
            checked = enabled,
            onCheckedChange = { settings.enabled = it },
        )
        Column {
            Text("Last SMS received", style = MaterialTheme.typography.titleSmall)
            Hint(
                if (lastSms == null) {
                    "None yet. Send yourself a text like \"Your code is 482913\" to check that texts reach the app."
                } else {
                    "${formatTime(lastSms.time)} from ${lastSms.sender}\n${lastSms.outcome}"
                },
            )
        }
    }
}

@Composable
private fun TestCard(
    settings: AppSettings,
    version: Int,
    message: String,
    onMessageChange: (String) -> Unit,
    sender: String,
    onSenderChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val result = remember(message, sender, version) {
        if (message.isBlank()) null else CodeExtractor(settings.extractorConfig()).extract(message, sender.trim().ifEmpty { null })
    }
    SectionCard("Test a message", modifier = modifier) {
        Hint("Paste a text here, or share one to Code Copier from your messaging app, to see what would be copied and why.")
        OutlinedTextField(message, onMessageChange, Modifier.fillMaxWidth(), label = { Text("Message") }, minLines = 3)
        OutlinedTextField(sender, onSenderChange, Modifier.fillMaxWidth(), label = { Text("Sender (optional)") }, singleLine = true)
        if (result != null) ExtractionView(result, onCopy = { Clipboard.copy(context, it, settings.markSensitive) })
    }
}

@Composable
private fun ExtractionView(result: Extraction, onCopy: (String) -> Unit) {
    Column {
        Text(
            when (result.confidence) {
                Confidence.HIGH -> "Would copy ${result.code}"
                Confidence.LOW -> "Would offer ${result.code} in a notification"
                Confidence.NONE -> "Nothing would be copied"
            },
            style = MaterialTheme.typography.titleSmall,
        )
        Hint(result.summary)
    }
    result.candidates.forEach { candidate ->
        Column {
            Text(candidate.code, fontFamily = FontFamily.Monospace)
            Hint(candidate.rejectedBecause?.let { "Dropped: $it" } ?: "${candidate.score} points: ${candidate.notes.joinToString(", ")}")
        }
    }
    result.code?.let { code -> OutlinedButton(onClick = { onCopy(code) }) { Text("Copy $code") } }
}

@Composable
private fun HistoryCard(settings: AppSettings, version: Int) {
    val context = LocalContext.current
    val history = remember(version) { settings.history }
    SectionCard(
        "Recent codes",
        action = { if (history.isNotEmpty()) TextButton(onClick = settings::clearHistory) { Text("Clear") } },
    ) {
        if (history.isEmpty()) {
            Hint("Codes appear here after they're copied or offered.")
        } else {
            history.forEach { entry ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { Clipboard.copy(context, entry.code, settings.markSensitive) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(entry.code, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
                    Column(horizontalAlignment = Alignment.End) {
                        Hint(entry.sender)
                        Hint("${if (entry.copied) "Copied" else "Offered"} · ${formatTime(entry.time)}")
                    }
                }
            }
            Hint("Tap a code to copy it again.")
        }
    }
}

@Composable
private fun SettingsCard(settings: AppSettings, version: Int) {
    val markSensitive = remember(version) { settings.markSensitive }
    SectionCard("Detection settings") {
        SwitchRow(
            title = "Mark copied codes as sensitive",
            description = "Hides the code in Android's clipboard preview. Turn this off if Gboard stops suggesting the code.",
            checked = markSensitive,
            onCheckedChange = { settings.markSensitive = it },
        )
        LinesEditor(
            title = "Keywords",
            help = "A text must contain one of these before the app looks for a code. One per line.",
            saved = remember(version) { settings.keywordsText },
            onSave = { settings.keywordsText = it },
            defaultValue = AppSettings.DEFAULT_KEYWORDS_TEXT,
        )
        LinesEditor(
            title = "Blocked senders",
            help = "Texts from senders containing any of these are ignored. One per line.",
            saved = remember(version) { settings.blockedSendersText },
            onSave = { settings.blockedSendersText = it },
        )
        LinesEditor(
            title = "Sender rules",
            help = "For senders the general rules miss. One per line: SENDER => pattern. " +
                "The first (...) group is copied, and * as SENDER matches everyone. " +
                "Example: ACME => PIN:\\s*(\\d{4})",
            saved = remember(version) { settings.senderRulesText },
            onSave = { settings.senderRulesText = it },
            validate = { SenderRule.parse(it).errors },
        )
    }
}

@Composable
private fun LinesEditor(
    title: String,
    help: String,
    saved: String,
    onSave: (String) -> Unit,
    defaultValue: String? = null,
    validate: (String) -> List<String> = { emptyList() },
) {
    var text by rememberSaveable(saved) { mutableStateOf(saved) }
    val errors = remember(text) { validate(text) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Hint(help)
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), minLines = 2, isError = errors.isNotEmpty())
        errors.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onSave(text) }, enabled = text != saved && errors.isEmpty()) { Text("Save") }
            if (defaultValue != null && saved != defaultValue) {
                TextButton(onClick = { onSave(defaultValue) }) { Text("Reset to defaults") }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                action()
            }
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Hint(description)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun formatTime(time: Long): String =
    DateUtils.formatSameDayTime(time, System.currentTimeMillis(), DateFormat.MEDIUM, DateFormat.SHORT).toString()
