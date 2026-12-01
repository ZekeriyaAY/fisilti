package dev.fisilti.keyboard

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private val LANGUAGES = listOf("tr" to "Turkish", "en" to "English", "de" to "German", "" to "Auto-detect")

class SettingsActivity : ComponentActivity() {
    private var micGranted by mutableStateOf(false)
    private var imeEnabled by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { FisiltiTheme { SettingsScreen() } }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        micGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        imeEnabled = getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == packageName }
    }

    @Composable
    private fun SettingsScreen() {
        val prefs = remember { prefsFlow }.collectAsState(initial = null).value
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { padding ->
            if (prefs == null) return@Scaffold
            Column(
                Modifier
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Fısıltı", style = MaterialTheme.typography.headlineMedium)
                TryItSection()
                SetupSection()
                ApiKeySection()
                KeyboardSection(prefs)
                TranscriptionSection(prefs)
                SilenceSection(prefs)
                HistorySection(prefs)
            }
        }
    }

    @Composable
    private fun SetupSection() {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            refreshStatus()
            if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            }
        }
        Section("Setup") {
            StatusRow("Microphone permission", micGranted, "Granted", "Not granted")
            if (!micGranted) {
                Button(onClick = { launcher.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Grant microphone access") }
            }
            StatusRow("Keyboard", imeEnabled, "Enabled", "Not enabled")
            Text(
                "1. Open keyboard settings and enable Fısıltı.\n" +
                    "2. Tap a text field, then switch to Fısıltı with the keyboard button or \"Choose keyboard\".",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }) {
                    Text("Keyboard settings")
                }
                OutlinedButton(onClick = { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }) {
                    Text("Choose keyboard")
                }
            }
        }
    }

    @Composable
    private fun TryItSection() {
        var text by remember { mutableStateOf("") }
        Section("Try it") {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Tap here and switch to Fısıltı") },
                minLines = 3,
            )
        }
    }

    @Composable
    private fun ApiKeySection() {
        val scope = rememberCoroutineScope()
        val input = rememberTextFieldState()
        var loaded by remember { mutableStateOf(false) }
        var savedKey by remember { mutableStateOf<String?>(null) }
        var editing by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            savedKey = withContext(Dispatchers.IO) { ApiKey.load(this@SettingsActivity) }
            loaded = true
        }
        Section("Groq API key") {
            if (!loaded) return@Section
            val key = savedKey
            if (key != null && !editing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(key.take(4) + "••••••••" + key.takeLast(4), Modifier.weight(1f), fontFamily = FontFamily.Monospace)
                    TextButton(onClick = { editing = true }) { Text("Change") }
                    TextButton(onClick = {
                        scope.launch {
                            ApiKey.clear(this@SettingsActivity)
                            savedKey = null
                        }
                    }) { Text("Remove") }
                }
                return@Section
            }
            OutlinedSecureTextField(
                state = input,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(if (editing) "New API key" else "API key") },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = input.text.isNotBlank(), onClick = {
                    scope.launch {
                        val value = input.text.toString().trim()
                        withContext(Dispatchers.IO) { ApiKey.save(this@SettingsActivity, value) }
                        input.clearText()
                        savedKey = value
                        editing = false
                    }
                }) { Text("Save") }
                if (editing) {
                    TextButton(onClick = {
                        input.clearText()
                        editing = false
                    }) { Text("Cancel") }
                }
                OutlinedButton(onClick = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys"))) }) {
                    Text("Get a key")
                }
            }
        }
    }

    @Composable
    private fun KeyboardSection(prefs: Prefs) {
        val scope = rememberCoroutineScope()
        Section("Keyboard") {
            SwitchRow("Delete whole words", prefs.deleteWords) { scope.launch { setPref(Keys.deleteWords, it) } }
            SwitchRow("Start recording when keyboard opens", prefs.autoStart) { scope.launch { setPref(Keys.autoStart, it) } }
        }
    }

    @Composable
    private fun TranscriptionSection(prefs: Prefs) {
        val scope = rememberCoroutineScope()
        var prompt by remember { mutableStateOf(prefs.prompt) }
        Section("Transcription") {
            Text("Language", style = MaterialTheme.typography.labelLarge)
            LANGUAGES.forEach { (code, label) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = prefs.language == code,
                            onClick = { scope.launch { setPref(Keys.language, code) } },
                            role = Role.RadioButton,
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = prefs.language == code, onClick = null)
                    Text(label, Modifier.padding(start = 12.dp))
                }
            }
            OutlinedTextField(
                value = prompt,
                onValueChange = {
                    prompt = it
                    scope.launch { setPref(Keys.prompt, it) }
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Custom words") },
                supportingText = { Text("Names and terms Whisper should recognize. Sent as the prompt.") },
                minLines = 2,
            )
        }
    }

    @Composable
    private fun SilenceSection(prefs: Prefs) {
        val scope = rememberCoroutineScope()
        val minDuration = rememberSliderState(prefs.minDurationMs / 1000f, 29, 0f..3f)
        val minLevel = rememberSliderState(prefs.minLevel.toFloat(), 79, 0f..8000f)
        Section("Silence guard") {
            SwitchRow("Don't send silent recordings", prefs.silenceGuard) { scope.launch { setPref(Keys.silenceGuard, it) } }
            Text("Minimum duration: %.1f s".format(minDuration.value))
            Slider(
                state = minDuration,
                onValueChange = { minDuration.value = it },
                enabled = prefs.silenceGuard,
                onValueChangeFinished = { scope.launch { setPref(Keys.minDurationMs, (minDuration.value * 1000).roundToInt()) } },
            )
            Text("Level threshold: ${minLevel.value.roundToInt()} / 32767")
            Slider(
                state = minLevel,
                onValueChange = { minLevel.value = it },
                enabled = prefs.silenceGuard,
                onValueChangeFinished = { scope.launch { setPref(Keys.minLevel, minLevel.value.roundToInt()) } },
            )
            Text(
                "A recording is not sent if it is shorter than the minimum or stays above the level threshold for less than 0.15 s in total.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    @Composable
    private fun HistorySection(prefs: Prefs) {
        val scope = rememberCoroutineScope()
        val size = rememberSliderState(prefs.historySize.toFloat(), 19, 0f..20f)
        val version by historyVersion.collectAsState()
        var entries by remember { mutableStateOf(emptyList<Entry>()) }
        LaunchedEffect(version) { entries = withContext(Dispatchers.IO) { History(this@SettingsActivity).list() } }
        val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
        Section("History") {
            val n = size.value.roundToInt()
            Text(if (n == 0) "Off: no audio or text is stored" else "Keep the last $n recordings")
            Slider(
                state = size,
                onValueChange = { size.value = it },
                onValueChangeFinished = {
                    scope.launch {
                        setPref(Keys.historySize, n)
                        withContext(Dispatchers.IO) { History(this@SettingsActivity).trim(n) }
                    }
                },
            )
            if (entries.isNotEmpty()) {
                Text("Tap a transcript to copy it.", style = MaterialTheme.typography.bodySmall)
                entries.forEach { entry ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable(enabled = !entry.text.isNullOrEmpty()) { copy(entry.text!!) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.text?.ifEmpty { "(empty)" } ?: "No transcript", maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(
                                dateFormat.format(Date(entry.id)) + if (entry.text == null) " · Failed" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (entry.text == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!entry.text.isNullOrEmpty()) {
                            Icon(painterResource(R.drawable.ic_copy), contentDescription = "Copy", Modifier.padding(start = 12.dp).size(20.dp))
                        }
                    }
                }
                OutlinedButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { History(this@SettingsActivity).clear() }
                        Toast.makeText(this@SettingsActivity, "History deleted", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Delete all history") }
            }
        }
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Fısıltı", text))
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun StatusRow(label: String, ok: Boolean, okText: String, notOkText: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Surface(
            shape = CircleShape,
            color = if (ok) colors.primaryContainer else colors.errorContainer,
            contentColor = if (ok) colors.onPrimaryContainer else colors.onErrorContainer,
        ) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(if (ok) R.drawable.ic_check else R.drawable.ic_close), contentDescription = null, Modifier.size(16.dp))
                Text(if (ok) okText else notOkText, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
