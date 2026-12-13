package com.headscroll.core

import kotlin.math.max

/**
 * Paramètres du [CommandDetector], dans l'unité du signal (degrés pour la tête, ratio pour le regard).
 *
 * @param deadZone zone morte autour de la position neutre. Revenir dedans réarme le détecteur.
 * @param triggerRatio fraction de l'amplitude calibrée à franchir pour déclencher (0.6 = 60 %).
 * @param minHoldMs durée minimale pendant laquelle le seuil doit rester franchi.
 * @param cooldownMs délai minimal entre deux déclenchements.
 * @param mapping direction → commande. Une direction absente est désactivée.
 * @param ignoreMultipleFaces si vrai, aucune action quand plusieurs visages sont visibles.
 * @param maxSampleGapMs au-delà de cet écart entre deux images, un mouvement en cours est ignoré.
 */
data class DetectorConfig(
    val deadZone: Float = 10f,
    val triggerRatio: Float = 0.6f,
    val minHoldMs: Long = 150,
    val cooldownMs: Long = 600,
    val mapping: Map<Direction, Command> = DEFAULT_MAPPING,
    val ignoreMultipleFaces: Boolean = false,
    val maxSampleGapMs: Long = 500,
) {
    init {
        require(deadZone >= 0f) { "deadZone doit être positive" }
        require(triggerRatio in 0.05f..1.5f) { "triggerRatio hors limites" }
        require(minHoldMs >= 0 && cooldownMs >= 0)
    }

    /** Seuil de déclenchement pour une direction donnée (toujours au-dessus de la zone morte). */
    fun triggerThreshold(calibration: Calibration, direction: Direction): Float =
        max(calibration.amplitude(direction) * triggerRatio, deadZone * MIN_TRIGGER_OVER_DEADZONE)

    /** Seuil sous lequel un appui long (accélération) est relâché : entre zone morte et déclenchement. */
    fun releaseThreshold(calibration: Calibration, direction: Direction): Float =
        (deadZone + triggerThreshold(calibration, direction)) / 2f

    companion object {
        const val MIN_TRIGGER_OVER_DEADZONE = 1.25f

        val DEFAULT_MAPPING: Map<Direction, Command> = mapOf(
            Direction.DOWN to Command.NEXT_VIDEO,
            Direction.UP to Command.PREVIOUS_VIDEO,
            Direction.RIGHT to Command.FAST_FORWARD,
            Direction.LEFT to Command.PLAY_PAUSE,
        )
    }
}
