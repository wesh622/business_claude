package com.headscroll.ui.test

import android.app.Application
import android.widget.Toast
import androidx.camera.core.ImageProxy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.headscroll.accessibility.HeadScrollAccessibilityService
import com.headscroll.appContainer
import com.headscroll.core.Calibration
import com.headscroll.core.Command
import com.headscroll.core.DetectorEvent
import com.headscroll.core.DetectorSnapshot
import com.headscroll.core.TrackingMode
import com.headscroll.detection.PipelineConfig
import com.headscroll.detection.TrackingPipeline
import com.headscroll.detection.gaze.MediaPipeGazeTracker
import com.headscroll.detection.head.MlKitHeadTracker
import com.headscroll.ui.common.FrontCameraAnalysis
import com.headscroll.ui.common.PositionDot
import com.headscroll.ui.common.ScreenScaffold
import com.headscroll.core.labelFr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Locale

data class TestUiState(
    val mode: TrackingMode? = null,
    val snapshot: DetectorSnapshot = DetectorSnapshot.EMPTY,
    val rawText: String = "",
    val lastCommand: String? = null,
    val lastCommandAt: Long = 0,
    val gazeFallback: Boolean = false,
)

/** Mode test (§6.6) : même chaîne de détection que le service, sans envoyer de geste. */
class TestModeViewModel(app: Application) : AndroidViewModel(app) {
    private val pipeline = TrackingPipeline(
        headTrackerFactory = { MlKitHeadTracker() },
        gazeTrackerFactory = { MediaPipeGazeTracker(app) },
    )
    private val _state = MutableStateFlow(TestUiState())
    val state: StateFlow<TestUiState> = _state.asStateFlow()

    init {
        val c = app.appContainer
        viewModelScope.launch {
            combine(c.settings.settings, c.settings.calibrations, c.billing.status) { s, cal, premium ->
                val mode = s.effectiveMode(premium.isPremium)
                PipelineConfig(
                    mode = mode,
                    headCalibration = cal.head ?: Calibration.DEFAULT_HEAD,
                    gazeCalibration = cal.gaze ?: Calibration.DEFAULT_GAZE,
                    headConfig = s.detectorConfig(TrackingMode.HEAD),
                    gazeConfig = s.detectorConfig(TrackingMode.GAZE),
                )
            }.collect { config ->
                pipeline.configure(config, android.os.SystemClock.elapsedRealtime())
                _state.value = _state.value.copy(mode = config.mode)
            }
        }
    }

    fun onFrame(image: ImageProxy, timestampMs: Long) {
        val out = pipeline.process(image, timestampMs) ?: return
        val raw = out.raw
        val text = buildString {
            append("Visages : ${raw.faceCount}\n")
            raw.head?.let { append(String.format(Locale.FRANCE, "Tête  X (haut/bas) %6.1f°   Y (g/d) %6.1f°\n", it.pitch, it.yaw)) }
            raw.gaze?.let {
                append(String.format(Locale.FRANCE, "Regard  V %.3f   H %.3f   %s\n", it.vertical, it.horizontal, if (it.confident) "fiable" else "peu fiable"))
            }
            append(String.format(Locale.FRANCE, "Lissé  %.2f / %.2f", out.sample.vertical, out.sample.horizontal))
        }
        val triggered = out.events.filterIsInstance<DetectorEvent.Triggered>().lastOrNull()
        _state.value = _state.value.copy(
            snapshot = out.snapshot,
            rawText = text,
            gazeFallback = out.gazeFallback,
            lastCommand = triggered?.command?.labelFr ?: _state.value.lastCommand,
            lastCommandAt = if (triggered != null) timestampMs else _state.value.lastCommandAt,
        )
    }

    override fun onCleared() {
        pipeline.release()
    }
}

@Composable
fun TestModeScreen(onBack: () -> Unit) {
    val vm: TestModeViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val mode = state.mode

    ScreenScaffold(title = "Mode test", onBack = onBack) {
        Text("Aucun geste n'est envoyé : bougez la tête pour vérifier la détection.", style = MaterialTheme.typography.bodyMedium)
        if (mode != null) {
            FrontCameraAnalysis(rgba = mode == TrackingMode.GAZE, fps = 15, showPreview = true, onFrame = vm::onFrame)
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Commande détectée : ${state.lastCommand ?: "—"}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    when {
                        !state.snapshot.faceDetected -> "Aucun visage"
                        state.snapshot.holding != null -> "Maintien : ${state.snapshot.holding?.labelFr}"
                        state.snapshot.armed -> "Prêt"
                        else -> "Revenez en position neutre"
                    },
                )
                if (state.gazeFallback) Text("Regard peu fiable : repli sur la tête", color = MaterialTheme.colorScheme.tertiary)
                Text(state.rawText, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            PositionDot(
                position = state.snapshot.normalized.takeIf { state.snapshot.faceDetected },
                threshold = 0.6f,
                highlight = state.snapshot.candidate != null,
                modifier = Modifier.widthIn(max = 220.dp),
            )
        }

        Text("Tester les gestes", style = MaterialTheme.typography.titleMedium)
        Text(
            "Appuyez, puis ouvrez TikTok, YouTube ou Instagram : le geste sera envoyé après 5 secondes.",
            style = MaterialTheme.typography.bodySmall,
        )
        GestureTestButtons { command ->
            val service = HeadScrollAccessibilityService.instance
            if (service == null) {
                Toast.makeText(context, "Activez d'abord le service d'accessibilité.", Toast.LENGTH_LONG).show()
            } else {
                PendingGestureTest.schedule(service, command)
            }
        }
    }
}

@Composable
private fun GestureTestButtons(onTest: (Command) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { onTest(Command.NEXT_VIDEO) }, modifier = Modifier.weight(1f)) { Text("Suivante") }
            OutlinedButton(onClick = { onTest(Command.PREVIOUS_VIDEO) }, modifier = Modifier.weight(1f)) { Text("Précédente") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { onTest(Command.PLAY_PAUSE) }, modifier = Modifier.weight(1f)) { Text("Pause") }
            OutlinedButton(onClick = { onTest(Command.FAST_FORWARD) }, modifier = Modifier.weight(1f)) { Text("Accélérer 3 s") }
        }
        OutlinedButton(onClick = { onTest(Command.LIKE) }, modifier = Modifier.fillMaxWidth()) { Text("J'aime (double tap)") }
    }
}

/** Planifie un geste de test indépendamment de l'écran (qui passe en arrière-plan). */
private object PendingGestureTest {
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    fun schedule(service: HeadScrollAccessibilityService, command: Command) {
        handler.postDelayed({
            service.performCommand(command)
            if (command.isHold) handler.postDelayed({ service.releaseHold() }, 3_000)
        }, 5_000)
    }
}
