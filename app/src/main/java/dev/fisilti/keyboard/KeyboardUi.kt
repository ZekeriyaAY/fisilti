package dev.fisilti.keyboard

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private const val HOLD_MS = 400

enum class Phase { Idle, Recording, Sending }

class KeyboardState {
    var phase by mutableStateOf(Phase.Idle)
    var level by mutableFloatStateOf(0f)
    var elapsedMs by mutableLongStateOf(0L)
    var message by mutableStateOf<String?>(null)
    var historyEnabled by mutableStateOf(false)
    var deleteWords by mutableStateOf(true)
    var showHistory by mutableStateOf(false)
    var entries by mutableStateOf(emptyList<Entry>())
}

@Composable
fun Keyboard(ime: FisiltiIme) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.tappableElement))
                .height(260.dp)
        ) {
            if (ime.state.showHistory) HistoryPanel(ime) else MainPanel(ime)
        }
    }
}

@Composable
private fun MainPanel(ime: FisiltiIme) {
    val s = ime.state
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val status = s.message ?: when (s.phase) {
            Phase.Idle -> "Tap or hold to speak"
            Phase.Recording -> "%d:%02d".format(s.elapsedMs / 60000, s.elapsedMs / 1000 % 60)
            Phase.Sending -> "Transcribing…"
        }
        Box(Modifier.fillMaxWidth().height(44.dp)) {
            Text(
                status,
                Modifier.align(Alignment.Center).padding(horizontal = 48.dp),
                color = if (s.message != null) colors.error else colors.onSurfaceVariant,
                style = if (s.phase == Phase.Recording && s.message == null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
            IconButton(onClick = { ime.vibrate(); ime.openSettings() }, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings", tint = colors.onSurfaceVariant)
            }
        }
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                KeyButton(R.drawable.ic_keyboard, "Previous keyboard") { ime.vibrate(); ime.switchToPreviousInputMethod() }
                if (s.historyEnabled) {
                    KeyButton(R.drawable.ic_history, "History", enabled = s.phase == Phase.Idle) { ime.vibrate(); ime.openHistory() }
                }
            }
            MicButton(ime)
            Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                if (s.phase == Phase.Recording) {
                    KeyButton(R.drawable.ic_close, "Cancel") { ime.cancelRecording() }
                } else if (s.deleteWords) {
                    RepeatKey(R.drawable.ic_backspace, "Delete word", 250L, 150L) { ime.vibrate(); ime.deleteBackward() }
                } else {
                    RepeatKey(R.drawable.ic_backspace, "Delete", 90L, 35L) { ime.vibrate(); ime.deleteBackward() }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MicButton(ime: FisiltiIme) {
    val phase = ime.state.phase
    val recording = phase == Phase.Recording
    val colors = MaterialTheme.colorScheme
    val buttonMorph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val haloMorph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie12Sided) }
    val path = remember { Path() }
    var pressed by remember { mutableStateOf(false) }
    var rotation by remember { mutableFloatStateOf(0f) }
    val shape by animateFloatAsState(if (recording) 1f else 0f, spring(0.5f, Spring.StiffnessLow))
    val level by animateFloatAsState(if (recording) ime.state.level else 0f, spring(0.6f, Spring.StiffnessMediumLow))
    val echo by animateFloatAsState(if (recording) ime.state.level else 0f, spring(0.8f, Spring.StiffnessVeryLow))
    val press by animateFloatAsState(if (pressed) 0.88f else 1f, spring(0.4f, Spring.StiffnessMedium))
    val color by animateColorAsState(if (recording) colors.primary else colors.primaryContainer, spring(stiffness = Spring.StiffnessMediumLow))
    val haloColor = colors.primary
    LaunchedEffect(recording) {
        if (!recording) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) withFrameMillis {
            rotation = (rotation + (it - last) * (0.03f + level * 0.15f)) % 360f
            last = it
        }
    }
    Box(Modifier.size(140.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(96.dp)
                .graphicsLayer {
                    scaleX = press
                    scaleY = press
                }
                .drawBehind {
                    if (shape > 0.01f) {
                        drawMorph(haloMorph, path, shape, -rotation * 0.6f, 1f + echo * 0.7f, haloColor.copy(alpha = 0.14f * shape))
                        drawMorph(haloMorph, path, shape, rotation * 0.8f, 1f + level * 0.4f, haloColor.copy(alpha = 0.24f * shape))
                    }
                    drawMorph(buttonMorph, path, shape, rotation, 1f, color)
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        pressed = true
                        val wasRecording = ime.state.phase == Phase.Recording
                        ime.startRecording()
                        var up: PointerInputChange
                        do {
                            val event = awaitPointerEvent()
                            up = event.changes.first()
                        } while (event.changes.any { it.pressed })
                        pressed = false
                        if (wasRecording || up.uptimeMillis - down.uptimeMillis >= HOLD_MS) ime.stopAndSend()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                phase,
                transitionSpec = {
                    (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + scaleIn(spring(0.5f, Spring.StiffnessMediumLow), 0.6f))
                        .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMedium)) + scaleOut(targetScale = 0.6f))
                },
            ) { p ->
                when (p) {
                    Phase.Sending -> LoadingIndicator(color = colors.onPrimaryContainer)
                    else -> Icon(
                        painterResource(if (p == Phase.Recording) R.drawable.ic_stop else R.drawable.ic_mic),
                        contentDescription = if (p == Phase.Recording) "Stop and send" else "Record",
                        tint = if (p == Phase.Recording) colors.onPrimary else colors.onPrimaryContainer,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun DrawScope.drawMorph(morph: Morph, path: Path, progress: Float, rotation: Float, scale: Float, color: Color) {
    path.rewind()
    morph.toPath(progress, path)
    withTransform({
        rotate(rotation)
        scale(scale)
        scale(size.width, size.height, Offset.Zero)
    }) { drawPath(path, color) }
}

@Composable
private fun KeyButton(@DrawableRes icon: Int, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(56.dp), enabled = enabled) {
        Icon(painterResource(icon), contentDescription = description)
    }
}

@Composable
private fun RepeatKey(
    @DrawableRes icon: Int,
    description: String,
    startInterval: Long,
    minInterval: Long,
    onRepeat: () -> Unit,
) {
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .pointerInput(startInterval, minInterval) {
                detectTapGestures(onPress = {
                    coroutineScope {
                        val job = launch {
                            onRepeat()
                            delay(400)
                            var interval = startInterval
                            while (true) {
                                onRepeat()
                                delay(interval)
                                interval = (interval - 8).coerceAtLeast(minInterval)
                            }
                        }
                        tryAwaitRelease()
                        job.cancel()
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = description, tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
private fun HistoryPanel(ime: FisiltiIme) {
    val s = ime.state
    val colors = MaterialTheme.colorScheme
    val dateFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { ime.vibrate(); s.showHistory = false }) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
            Text("History", style = MaterialTheme.typography.titleMedium)
        }
        if (s.entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No recordings yet", color = colors.onSurfaceVariant)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                items(s.entries, key = { it.id }) { entry ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(colors.surfaceContainerHigh)
                            .clickable(enabled = s.phase == Phase.Idle) {
                                ime.vibrate()
                                if (entry.text == null) ime.retry(entry) else if (entry.text.isNotEmpty()) ime.insert(entry.text)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Column {
                            Text(
                                entry.text?.ifEmpty { "(empty)" } ?: "No transcript",
                                color = if (entry.text == null) colors.onSurfaceVariant else colors.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                dateFormat.format(Date(entry.id)) + if (entry.text == null) " · Failed, tap to retry" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (entry.text == null) colors.error else colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
