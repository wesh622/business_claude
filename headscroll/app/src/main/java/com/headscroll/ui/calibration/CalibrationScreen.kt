package com.headscroll.ui.calibration

import android.app.Application
import androidx.camera.core.ImageProxy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.headscroll.appContainer
import com.headscroll.core.AxisPoint
import com.headscroll.core.Calibration
import com.headscroll.core.CalibrationHint
import com.headscroll.core.CalibrationInput
import com.headscroll.core.CalibrationParams
import com.headscroll.core.CalibrationSession
import com.headscroll.core.CalibrationStep
import com.headscroll.core.Direction
import com.headscroll.core.TrackingMode
import com.headscroll.detection.FaceTracker
import com.headscroll.detection.gaze.MediaPipeGazeTracker
import com.headscroll.detection.head.MlKitHeadTracker
import com.headscroll.ui.common.FrontCameraAnalysis
import com.headscroll.ui.common.PositionDot
import com.headscroll.ui.common.ScreenScaffold
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CalibrationUiState(
    val step: CalibrationStep = CalibrationStep.NEUTRAL,
    val stepNumber: Int = 1,
    val stepCount: Int = 5,
    val stepProgress: Float = 0f,
    val hint: CalibrationHint = CalibrationHint.NONE,
    val dot: AxisPoint? = null,
    val canSkip: Boolean = false,
    val problems: List<String> = emptyList(),
    val saved: Boolean = false,
)

class CalibrationViewModel(app: Application, val mode: TrackingMode) : AndroidViewModel(app) {
    private val params = CalibrationParams.forMode(mode)
    private var session = CalibrationSession(params)
    private val tracker: FaceTracker = if (mode == TrackingMode.HEAD) MlKitHeadTracker() else MediaPipeGazeTracker(app)
    private val reference = Calibration.default(mode)

    private val _state = MutableStateFlow(CalibrationUiState(stepCount = session.stepCount))
    val state: StateFlow<CalibrationUiState> = _state.asStateFlow()

    /** Thread d'analyse caméra. */
    @Synchronized
    fun onFrame(image: ImageProxy, timestampMs: Long) {
        if (session.isDone) return
        val raw = tracker.analyze(image, timestampMs)
        val point: AxisPoint?
        val headPose: AxisPoint?
        if (mode == TrackingMode.HEAD) {
            point = raw.head?.let { AxisPoint(it.pitch, it.yaw) }
            headPose = null
        } else {
            point = raw.gaze?.takeIf { it.confident }?.let { AxisPoint(it.vertical, it.horizontal) }
            headPose = raw.head?.let { AxisPoint(it.pitch, it.yaw) }
        }
        val progress = session.feed(CalibrationInput(timestampMs, point.takeIf { raw.faceCount > 0 }, headPose))

        _state.value = _state.value.copy(
            step = progress.step,
            stepNumber = session.stepNumber.coerceAtMost(session.stepCount),
            stepProgress = progress.stepProgress,
            hint = progress.hint,
            dot = point?.let { dotPosition(it) },
            canSkip = session.canSkipCurrentStep(),
        )
        if (session.isDone) finish()
    }

    /** Position du point : écart à la position neutre rapporté à une amplitude typique. */
    private fun dotPosition(p: AxisPoint): AxisPoint {
        val n = session.neutralPoint ?: return AxisPoint.ZERO
        val d = p - n
        val ampV = reference.amplitude(Direction.UP)
        val ampH = reference.amplitude(Direction.RIGHT)
        // Le sens exact n'est connu qu'après calibration : on affiche « haut = valeur qui augmente ».
        return AxisPoint((d.vertical / ampV).coerceIn(-1f, 1f), (d.horizontal / ampH).coerceIn(-1f, 1f))
    }

    @Synchronized
    fun skip() {
        session.skipCurrentStep()
        _state.value = _state.value.copy(step = session.step, canSkip = session.canSkipCurrentStep())
        if (session.isDone) finish()
    }

    @Synchronized
    fun restart() {
        session = CalibrationSession(params)
        _state.value = CalibrationUiState(stepCount = session.stepCount)
    }

    private fun finish() {
        val result = session.result() ?: return
        val check = result.validate(params.minAmplitude)
        if (!check.isValid) {
            _state.value = _state.value.copy(problems = check.problems)
            return
        }
        viewModelScope.launch {
            getApplication<Application>().appContainer.settings.saveCalibration(mode, result)
            _state.value = _state.value.copy(saved = true)
        }
    }

    override fun onCleared() {
        synchronized(this) { tracker.close() }
    }

    class Factory(private val app: Application, private val mode: TrackingMode) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = CalibrationViewModel(app, mode) as T
    }
}

/** Calibration guidée avec retour visuel en direct (§5, §6.2). */
@Composable
fun CalibrationScreen(mode: TrackingMode, onDone: () -> Unit, onBack: (() -> Unit)?) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as Application
    val vm: CalibrationViewModel = viewModel(key = "calibration-$mode", factory = CalibrationViewModel.Factory(app, mode))
    val state by vm.state.collectAsStateWithLifecycle()

    ScreenScaffold(title = if (mode == TrackingMode.HEAD) "Calibration – tête" else "Calibration – regard", onBack = onBack) {
        if (!state.saved && state.problems.isEmpty()) {
            FrontCameraAnalysis(
                rgba = mode == TrackingMode.GAZE,
                fps = 15,
                showPreview = false,
                onFrame = vm::onFrame,
            )
        }

        when {
            state.saved -> {
                Text("Calibration terminée ✓", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Vos seuils sont enregistrés. Vous pourrez recalibrer à tout moment dans les réglages.")
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Terminer") }
            }
            state.problems.isNotEmpty() -> {
                Text("La calibration n'est pas exploitable", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.error)
                state.problems.forEach { Text("• $it") }
                Button(onClick = vm::restart, modifier = Modifier.fillMaxWidth()) { Text("Recommencer") }
            }
            else -> {
                Text("Étape ${state.stepNumber} sur ${state.stepCount}", style = MaterialTheme.typography.labelLarge)
                Text(instructionFor(state.step, mode), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                LinearProgressIndicator(progress = { state.stepProgress }, modifier = Modifier.fillMaxWidth())
                Text(hintText(state.hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    PositionDot(
                        position = state.dot,
                        threshold = 0.6f,
                        highlight = state.stepProgress > 0f,
                        modifier = Modifier.widthIn(max = 280.dp).padding(8.dp),
                    )
                }
                if (state.canSkip) {
                    OutlinedButton(onClick = vm::skip, modifier = Modifier.fillMaxWidth()) { Text("Passer cette étape") }
                }
                TextButton(onClick = vm::restart, modifier = Modifier.fillMaxWidth()) { Text("Recommencer depuis le début") }
            }
        }
        Text(
            "Tenez le téléphone comme pour regarder une vidéo, dans un endroit éclairé.",
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun instructionFor(step: CalibrationStep, mode: TrackingMode): String {
    val what = if (mode == TrackingMode.HEAD) "la tête" else "les yeux"
    return when (step) {
        CalibrationStep.NEUTRAL -> "Regardez l'écran normalement, sans bouger"
        CalibrationStep.UP -> if (mode == TrackingMode.HEAD) "Levez la tête et gardez la position" else "Regardez vers le haut de l'écran, sans bouger la tête"
        CalibrationStep.DOWN -> if (mode == TrackingMode.HEAD) "Baissez la tête et gardez la position" else "Regardez vers le bas de l'écran, sans bouger la tête"
        CalibrationStep.LEFT -> "Tournez $what vers la gauche et gardez la position"
        CalibrationStep.RIGHT -> "Tournez $what vers la droite et gardez la position"
        CalibrationStep.HEAD_TURN_HORIZONTAL -> "Fixez le centre de l'écran et tournez légèrement la tête vers la droite"
        CalibrationStep.HEAD_TURN_VERTICAL -> "Fixez le centre de l'écran et levez légèrement la tête"
        CalibrationStep.DONE -> "Terminé"
    }
}

private fun hintText(hint: CalibrationHint): String = when (hint) {
    CalibrationHint.NONE -> ""
    CalibrationHint.NO_FACE -> "Visage non détecté : placez votre visage face à la caméra."
    CalibrationHint.HOLD_STILL -> "Ne bougez pas…"
    CalibrationHint.MOVE_MORE -> "Faites un mouvement un peu plus marqué."
    CalibrationHint.WRONG_DIRECTION -> "Ce n'est pas le bon sens."
    CalibrationHint.RETURN_TO_NEUTRAL -> "Revenez en position normale."
    CalibrationHint.KEEP_HOLDING -> "Parfait, gardez la position…"
}
