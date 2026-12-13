package com.headscroll.core

import kotlin.math.abs

/** Évènement produit par le détecteur. */
sealed interface DetectorEvent {
    val command: Command
    val timestampMs: Long

    /** Commande déclenchée (pour [Command.FAST_FORWARD] : début de l'appui long). */
    data class Triggered(override val command: Command, val direction: Direction, override val timestampMs: Long) : DetectorEvent

    /** Fin d'un appui long. */
    data class HoldReleased(override val command: Command, override val timestampMs: Long) : DetectorEvent
}

/** État courant, pour l'affichage (mode test, calibration, point qui bouge). */
data class DetectorSnapshot(
    val faceDetected: Boolean,
    /** Écart à la position neutre. */
    val delta: AxisPoint,
    /** Position normalisée dans [-1, 1] (1 = amplitude calibrée), haut et droite positifs. */
    val normalized: AxisPoint,
    val candidate: Direction?,
    val armed: Boolean,
    val holding: Command?,
) {
    companion object {
        val EMPTY = DetectorSnapshot(false, AxisPoint.ZERO, AxisPoint.ZERO, null, armed = false, holding = null)
    }
}

/**
 * Transforme une suite de mesures (déjà lissées) en commandes.
 *
 * Règles (cahier des charges §5) :
 * - zone morte autour de la position neutre ;
 * - hystérésis : une commande se déclenche en franchissant le seuil et ne peut se redéclencher
 *   qu'après un retour dans la zone morte ;
 * - durée minimale du mouvement ([DetectorConfig.minHoldMs]) ;
 * - cooldown entre deux commandes ;
 * - aucun visage (ou plusieurs, si l'option est active) : aucune action, et un appui long en cours est relâché.
 *
 * Classe sans dépendance Android et non thread-safe : appeler [process] depuis un seul thread.
 */
class CommandDetector(
    calibration: Calibration,
    config: DetectorConfig,
) {
    private enum class Phase { ARMED, PENDING, LATCHED }

    var calibration: Calibration = calibration
        private set
    var config: DetectorConfig = config
        private set

    private var phase = Phase.LATCHED // on attend une première position neutre avant toute action
    private var pendingDirection: Direction? = null
    private var pendingSinceMs = 0L
    private var lastTriggerMs: Long? = null
    private var lastSampleMs: Long? = null
    private var holding: Direction? = null

    var snapshot: DetectorSnapshot = DetectorSnapshot.EMPTY
        private set

    /** Change les réglages. Un appui long en cours est relâché via les évènements retournés. */
    fun reconfigure(calibration: Calibration, config: DetectorConfig, nowMs: Long): List<DetectorEvent> {
        val events = mutableListOf<DetectorEvent>()
        releaseHold(events, nowMs)
        this.calibration = calibration
        this.config = config
        phase = Phase.LATCHED
        pendingDirection = null
        return events
    }

    /** Remet à zéro (ex. caméra coupée). Retourne la fin de l'appui long éventuel. */
    fun reset(nowMs: Long): List<DetectorEvent> {
        val events = mutableListOf<DetectorEvent>()
        releaseHold(events, nowMs)
        phase = Phase.LATCHED
        pendingDirection = null
        lastSampleMs = null
        snapshot = DetectorSnapshot.EMPTY
        return events
    }

    fun process(sample: PoseSample): List<DetectorEvent> {
        val t = sample.timestampMs
        val events = mutableListOf<DetectorEvent>()
        val gap = lastSampleMs?.let { t - it } ?: 0L
        lastSampleMs = t

        val usable = sample.faceCount >= 1 && sample.confident &&
            !(config.ignoreMultipleFaces && sample.faceCount > 1)
        if (!usable) {
            releaseHold(events, t)
            pendingDirection = null
            phase = Phase.LATCHED
            snapshot = DetectorSnapshot.EMPTY
            return events
        }

        val delta = sample.point - calibration.neutral
        val inNeutral = abs(delta.vertical) <= config.deadZone && abs(delta.horizontal) <= config.deadZone
        val candidate = strongestCandidate(delta)

        if (gap > config.maxSampleGapMs && phase == Phase.PENDING) {
            // Trop d'images perdues : on ne sait pas combien de temps le mouvement a duré.
            pendingSinceMs = t
        }

        when (phase) {
            Phase.LATCHED -> {
                holding?.let { dir ->
                    if (progress(delta, dir) < config.releaseThreshold(calibration, dir)) releaseHold(events, t)
                }
                if (inNeutral) {
                    releaseHold(events, t)
                    phase = Phase.ARMED
                }
            }

            Phase.ARMED, Phase.PENDING -> {
                if (candidate == null) {
                    phase = Phase.ARMED
                    pendingDirection = null
                } else {
                    if (phase == Phase.ARMED || candidate != pendingDirection) {
                        phase = Phase.PENDING
                        pendingDirection = candidate
                        pendingSinceMs = t
                    }
                    val heldLongEnough = t - pendingSinceMs >= config.minHoldMs
                    val cooledDown = lastTriggerMs?.let { t - it >= config.cooldownMs } ?: true
                    if (heldLongEnough && cooledDown) {
                        val command = config.mapping.getValue(candidate)
                        events += DetectorEvent.Triggered(command, candidate, t)
                        lastTriggerMs = t
                        phase = Phase.LATCHED
                        pendingDirection = null
                        if (command.isHold) holding = candidate
                    }
                }
            }
        }

        snapshot = DetectorSnapshot(
            faceDetected = true,
            delta = delta,
            normalized = normalized(delta),
            candidate = candidate,
            armed = phase != Phase.LATCHED,
            holding = holding?.let { config.mapping[it] },
        )
        return events
    }

    /** Projection signée de l'écart sur une direction (positive quand on va dans cette direction). */
    private fun progress(delta: AxisPoint, direction: Direction): Float =
        delta.along(direction) * calibration.sign(direction)

    private fun strongestCandidate(delta: AxisPoint): Direction? {
        var best: Direction? = null
        var bestScore = 1f
        for (d in Direction.entries) {
            if (d !in config.mapping) continue
            val score = progress(delta, d) / config.triggerThreshold(calibration, d)
            if (score >= bestScore) {
                best = d
                bestScore = score
            }
        }
        return best
    }

    private fun normalized(delta: AxisPoint): AxisPoint {
        fun axis(positive: Direction, negative: Direction): Float {
            val p = progress(delta, positive)
            val value = if (p >= 0) p / calibration.amplitude(positive).coerceAtLeast(EPS)
            else -progress(delta, negative) / calibration.amplitude(negative).coerceAtLeast(EPS)
            return value.coerceIn(-1f, 1f)
        }
        return AxisPoint(axis(Direction.UP, Direction.DOWN), axis(Direction.RIGHT, Direction.LEFT))
    }

    private fun releaseHold(events: MutableList<DetectorEvent>, t: Long) {
        val dir = holding ?: return
        holding = null
        events += DetectorEvent.HoldReleased(config.mapping[dir] ?: Command.FAST_FORWARD, t)
    }

    private companion object {
        const val EPS = 1e-4f
    }
}
