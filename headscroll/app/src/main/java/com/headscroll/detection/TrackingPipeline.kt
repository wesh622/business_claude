package com.headscroll.detection

import androidx.camera.core.ImageProxy
import com.headscroll.core.Calibration
import com.headscroll.core.CommandDetector
import com.headscroll.core.ConfidenceMonitor
import com.headscroll.core.DetectorConfig
import com.headscroll.core.DetectorEvent
import com.headscroll.core.DetectorSnapshot
import com.headscroll.core.GazeCompensator
import com.headscroll.core.PoseSample
import com.headscroll.core.PoseSmoother
import com.headscroll.core.TrackingMode

data class PipelineConfig(
    val mode: TrackingMode,
    val headCalibration: Calibration,
    val gazeCalibration: Calibration,
    val headConfig: DetectorConfig,
    val gazeConfig: DetectorConfig,
)

data class PipelineOutput(
    val events: List<DetectorEvent>,
    val snapshot: DetectorSnapshot,
    /** Mode réellement utilisé (le regard peut retomber en mode tête). */
    val activeMode: TrackingMode,
    val gazeFallback: Boolean,
    val raw: TrackerResult,
    val sample: PoseSample,
)

/**
 * Chaîne complète : image → moteur (ML Kit ou MediaPipe) → lissage → [CommandDetector].
 *
 * En mode regard, si la confiance est trop basse (lumière, lunettes, distance), bascule
 * automatiquement sur le mode tête pendant [fallbackDurationMs], puis réessaie (§13).
 *
 * [configure] et [process] peuvent être appelés depuis des threads différents.
 */
class TrackingPipeline(
    private val headTrackerFactory: () -> FaceTracker,
    private val gazeTrackerFactory: () -> FaceTracker,
    private val fallbackDurationMs: Long = 30_000,
) {
    private var config: PipelineConfig? = null
    private var headTracker: FaceTracker? = null
    private var gazeTracker: FaceTracker? = null

    private var activeMode = TrackingMode.HEAD
    private var fallbackUntilMs: Long? = null
    private var detector: CommandDetector? = null
    private var smoother: PoseSmoother = PoseSmoother.forHead()
    private var compensator: GazeCompensator? = null
    private val confidence = ConfidenceMonitor()

    /** Applique de nouveaux réglages. Retourne les évènements de relâchement éventuels. */
    @Synchronized
    fun configure(newConfig: PipelineConfig, nowMs: Long): List<DetectorEvent> {
        val previous = config
        config = newConfig
        if (previous?.mode != newConfig.mode) {
            fallbackUntilMs = null
            confidence.reset()
        }
        return rebuild(nowMs)
    }

    @Synchronized
    fun process(image: ImageProxy, timestampMs: Long): PipelineOutput? {
        val cfg = config ?: return null

        // Fin de la période de repli : on retente le regard.
        fallbackUntilMs?.let { until ->
            if (timestampMs >= until) {
                fallbackUntilMs = null
                confidence.reset()
                rebuild(timestampMs)
            }
        }

        val tracker = trackerFor(activeMode)
        val raw = tracker.analyze(image, timestampMs)
        val sample = toSample(raw)

        val events = mutableListOf<DetectorEvent>()
        if (cfg.mode == TrackingMode.GAZE && activeMode == TrackingMode.GAZE && raw.faceCount > 0) {
            // On ne compte que les images avec visage : un utilisateur absent n'est pas un échec du regard.
            if (confidence.record(timestampMs, sample.confident)) {
                fallbackUntilMs = timestampMs + fallbackDurationMs
                events += rebuild(timestampMs)
            }
        }

        val smoothed = smoother.smooth(sample)
        events += detector?.process(smoothed).orEmpty()
        return PipelineOutput(
            events = events,
            snapshot = detector?.snapshot ?: DetectorSnapshot.EMPTY,
            activeMode = activeMode,
            gazeFallback = fallbackUntilMs != null,
            raw = raw,
            sample = smoothed,
        )
    }

    /** Caméra coupée : relâche tout appui en cours. */
    @Synchronized
    fun reset(nowMs: Long): List<DetectorEvent> = detector?.reset(nowMs).orEmpty().also { smoother.reset() }

    /** Le flux caméra doit être en RGBA pour le mode regard (MediaPipe). */
    fun needsRgba(mode: TrackingMode) = mode == TrackingMode.GAZE

    @Synchronized
    fun release() {
        headTracker?.close()
        gazeTracker?.close()
        headTracker = null
        gazeTracker = null
    }

    private fun rebuild(nowMs: Long): List<DetectorEvent> {
        val cfg = config ?: return emptyList()
        val released = detector?.reset(nowMs).orEmpty()
        activeMode = if (cfg.mode == TrackingMode.GAZE && fallbackUntilMs == null) TrackingMode.GAZE else TrackingMode.HEAD
        val (calibration, detectorConfig) = if (activeMode == TrackingMode.HEAD) {
            cfg.headCalibration to cfg.headConfig
        } else {
            cfg.gazeCalibration to cfg.gazeConfig
        }
        detector = CommandDetector(calibration, detectorConfig)
        smoother = PoseSmoother.forMode(activeMode)
        compensator = if (activeMode == TrackingMode.GAZE) GazeCompensator(cfg.gazeCalibration) else null
        return released
    }

    private fun trackerFor(mode: TrackingMode): FaceTracker = when (mode) {
        TrackingMode.HEAD -> headTracker ?: headTrackerFactory().also { headTracker = it }
        TrackingMode.GAZE -> gazeTracker ?: gazeTrackerFactory().also { gazeTracker = it }
    }

    private fun toSample(raw: TrackerResult): PoseSample {
        if (raw.faceCount == 0) return PoseSample.noFace(raw.timestampMs)
        return if (activeMode == TrackingMode.HEAD) {
            val head = raw.head ?: return PoseSample.noFace(raw.timestampMs)
            PoseSample(raw.timestampMs, head.pitch, head.yaw, raw.faceCount)
        } else {
            val gaze = raw.gaze ?: return PoseSample.noFace(raw.timestampMs)
            compensator!!.compensate(raw.timestampMs, gaze, raw.head, raw.faceCount)
        }
    }
}
