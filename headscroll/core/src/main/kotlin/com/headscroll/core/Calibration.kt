package com.headscroll.core

import kotlin.math.abs
import kotlin.math.sign

/**
 * Résultat d'une calibration : position neutre + position atteinte pour chaque direction.
 *
 * Le signe de chaque direction est déduit de la calibration : on ne présume pas de la convention
 * d'axes du moteur de détection (ML Kit et MediaPipe n'ont pas les mêmes, et l'image de la caméra
 * frontale peut être en miroir).
 *
 * Pour le mode regard, [neutralHeadPose] et les coefficients de compensation servent à corriger
 * les petits mouvements de tête (voir [GazeCompensator]).
 */
data class Calibration(
    val neutral: AxisPoint,
    val up: AxisPoint,
    val down: AxisPoint,
    val left: AxisPoint,
    val right: AxisPoint,
    val neutralHeadPose: AxisPoint = AxisPoint.ZERO,
    val compensationVertical: Float = 0f,
    val compensationHorizontal: Float = 0f,
) {
    fun point(direction: Direction): AxisPoint = when (direction) {
        Direction.UP -> up
        Direction.DOWN -> down
        Direction.LEFT -> left
        Direction.RIGHT -> right
    }

    /** Écart signé entre la position calibrée et la position neutre, sur l'axe de la direction. */
    fun offset(direction: Direction): Float = (point(direction) - neutral).along(direction)

    /** +1 ou -1 : sens dans lequel la valeur mesurée évolue quand on va dans [direction]. */
    fun sign(direction: Direction): Float {
        val s = sign(offset(direction))
        return if (s == 0f) defaultSign(direction) else s
    }

    fun amplitude(direction: Direction): Float = abs(offset(direction))

    fun validate(minAmplitude: Float): CalibrationCheck {
        val problems = mutableListOf<String>()
        for (d in Direction.entries) {
            if (amplitude(d) < minAmplitude) problems += "Mouvement « ${d.labelFr} » trop faible"
        }
        if (sign(Direction.UP) == sign(Direction.DOWN)) problems += "Haut et bas vont dans le même sens"
        if (sign(Direction.LEFT) == sign(Direction.RIGHT)) problems += "Gauche et droite vont dans le même sens"
        return CalibrationCheck(problems)
    }

    companion object {
        private fun defaultSign(direction: Direction) =
            if (direction == Direction.UP || direction == Direction.RIGHT) 1f else -1f

        /**
         * Valeurs par défaut pour ML Kit (angles d'Euler en degrés : X positif = tête vers le haut).
         * Le sens gauche/droite dépend de l'appareil : la calibration le corrige.
         */
        val DEFAULT_HEAD = Calibration(
            neutral = AxisPoint(0f, 0f),
            up = AxisPoint(20f, 0f),
            down = AxisPoint(-20f, 0f),
            left = AxisPoint(0f, -25f),
            right = AxisPoint(0f, 25f),
        )

        /** Valeurs par défaut pour le regard (ratios iris / coins de l'œil, 0.5 = centre). */
        val DEFAULT_GAZE = Calibration(
            neutral = AxisPoint(0.5f, 0.5f),
            up = AxisPoint(0.38f, 0.5f),
            down = AxisPoint(0.62f, 0.5f),
            left = AxisPoint(0.5f, 0.38f),
            right = AxisPoint(0.5f, 0.62f),
        )

        fun default(mode: TrackingMode) = if (mode == TrackingMode.HEAD) DEFAULT_HEAD else DEFAULT_GAZE
    }
}

data class CalibrationCheck(val problems: List<String>) {
    val isValid: Boolean get() = problems.isEmpty()
}

val Direction.labelFr: String
    get() = when (this) {
        Direction.UP -> "haut"
        Direction.DOWN -> "bas"
        Direction.LEFT -> "gauche"
        Direction.RIGHT -> "droite"
    }
