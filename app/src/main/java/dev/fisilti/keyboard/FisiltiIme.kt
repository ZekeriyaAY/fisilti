package dev.fisilti.keyboard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.sqrt

private const val MIN_LOUD_MS = 150

class FisiltiIme : InputMethodService(), LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    val state = KeyboardState()
    private val scope = MainScope()
    private val recorder = Recorder()
    private lateinit var history: History
    private var prefs = Prefs()
    private var recordingId = 0L
    private var meterJob: Job? = null
    private var messageJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        history = History(this)
        scope.launch {
            prefsFlow.collect {
                prefs = it
                state.historyEnabled = it.historySize > 0
                state.deleteWords = it.deleteWords
            }
        }
    }

    override fun onCreateInputView(): View {
        window.window!!.decorView.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }
        return ComposeView(this).apply { setContent { FisiltiTheme { Keyboard(this@FisiltiIme) } } }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        if (!restarting) scope.launch { if (prefsFlow.first().autoStart) startRecording() }    }

    override fun onFinishInputView(finishingInput: Boolean) {
        cancelRecording()
        state.showHistory = false
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        super.onFinishInputView(finishingInput)
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onDestroy() {
        recorder.cancel()
        super.onDestroy()
        scope.cancel()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
    }

    fun startRecording() {
        if (state.phase != Phase.Idle) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return show("Microphone permission missing. Open Fısıltı to grant it.")
        }
        recordingId = System.currentTimeMillis()
        vibrate()
        try {
            recorder.start(this, File(cacheDir, "$recordingId.m4a"), prefs.minLevel) { stopAndSend() }
        } catch (e: Exception) {
            return show("Could not start recording")
        }
        state.message = null
        state.phase = Phase.Recording
        val start = SystemClock.elapsedRealtime()
        meterJob = scope.launch {
            while (true) {
                state.level = sqrt(recorder.sampleLevel() / 32767f)
                state.elapsedMs = SystemClock.elapsedRealtime() - start
                delay(50)
            }
        }
    }

    fun stopAndSend() {
        if (state.phase != Phase.Recording) return
        val recording = finishRecording()
        vibrate()
        if (recording == null) return show("Recording failed")
        val p = prefs
        if (p.silenceGuard && (recording.durationMs < p.minDurationMs || recording.loudMs < MIN_LOUD_MS)) {
            recording.file.delete()
            return show("Too short or too quiet, not sent")
        }
        transcribe(recording.file, recordingId, isNew = true)
    }

    fun cancelRecording() {
        if (state.phase != Phase.Recording) return
        finishRecording()?.file?.delete()
        vibrate()
    }

    fun deleteBackward() {
        val ic = currentInputConnection ?: return
        val before = if (prefs.deleteWords && ic.getSelectedText(0).isNullOrEmpty()) ic.getTextBeforeCursor(200, 0) else null
        if (before.isNullOrEmpty()) return sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        val wordEnd = before.indexOfLast { !it.isWhitespace() } + 1
        val wordStart = before.subSequence(0, wordEnd).indexOfLast { it.isWhitespace() } + 1
        ic.deleteSurroundingText(before.length - wordStart, 0)
    }

    fun openSettings() {
        requestHideSelf(0)
        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openHistory() {
        state.entries = history.list()
        state.showHistory = true
    }

    fun insert(text: String) {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(1, 0)
        val prefix = if (!before.isNullOrEmpty() && !before[0].isWhitespace()) " " else ""
        ic.commitText(prefix + text, 1)
    }

    fun retry(entry: Entry) {
        if (state.phase != Phase.Idle) return
        val file = history.audio(entry.id)
        if (!file.exists()) return show("Audio file not found")
        state.showHistory = false
        transcribe(file, entry.id, isNew = false)
    }

    private fun finishRecording(): Recording? {
        meterJob?.cancel()
        state.phase = Phase.Idle
        state.level = 0f
        return recorder.stop()
    }

    private fun transcribe(file: File, id: Long, isNew: Boolean) {
        state.phase = Phase.Sending
        state.message = null
        val p = prefs
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val key = ApiKey.load(this@FisiltiIme)
                    ?: return@withContext Result.failure(SttException("No API key. Add it in Fısıltı settings."))
                runCatching { Groq.transcribe(file, key, p.language, p.prompt) }
            }
            val text = result.getOrNull()?.let { if (Groq.isHallucination(it)) "" else it }
            withContext(Dispatchers.IO) {
                when {
                    !isNew && text == "" -> history.remove(id)
                    !isNew -> history.update(id, text, result.isSuccess)
                    p.historySize > 0 && text != "" -> history.add(file, id, text, result.isSuccess, p.historySize)
                    else -> file.delete()
                }
            }
            state.phase = Phase.Idle
            result.onFailure { show((it as? SttException)?.message ?: "Unexpected response from Groq") }
            when {
                text == null -> Unit
                text.isEmpty() -> show("No speech detected")
                isInputViewShown -> insert(text)
            }
        }
    }

    private fun show(message: String) {
        state.message = message
        messageJob?.cancel()
        messageJob = scope.launch {
            delay(3500)
            state.message = null
        }
    }

    fun vibrate() {
        getSystemService(VibratorManager::class.java).defaultVibrator
            .vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
    }
}
