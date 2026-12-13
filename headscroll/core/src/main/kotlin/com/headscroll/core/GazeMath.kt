package com.headscroll.core

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot

data class Point2(val x: Float, val y: Float) {
    operator fun minus(o: Point2) = Point2(x - o.x, y - o.y)
    operator fun plus(o: Point2) = Point2(x + o.x, y + o.y)
    infix fun dot(o: Point2) = x * o.x + y * o.y
    val length: Float get() = hypot(x, y)
}

/** Repères d'un œil, en coordonnées image (normalisées ou en pixels, peu importe). */
data class EyeLandmarks(
    val cornerA: Point2,
    val cornerB: Point2,
    val upperLid: Point2,
    val lowerLid: Point2,
    val iris: Point2,
)

/** Position du regard dans l'œil : 0.5 = centre ; [vertical] augmente vers le bas de l'image. */
data class GazeRatio(val vertical: Float, val horizontal: Float, val confident: Boolean)

/** Orientation de la tête en degrés. */
data class HeadPose(val pitch: Float, val yaw: Float, val roll: Float)

object GazeMath {
    /** En dessous, l'œil est considéré fermé (clignement) : mesure non fiable. */
    const val MIN_EYE_OPENNESS = 0.12f

    /**
     * Position de l'iris par rapport aux coins de l'œil.
     * Horizontal : projection sur l'axe coin gauche → coin droit de l'image (mêmes conventions pour
     * les deux yeux, sinon les mouvements s'annuleraient). Vertical : projection sur la perpendiculaire,
     * normalisée par la distance paupière supérieure → inférieure.
     */
    fun eyeRatio(eye: EyeLandmarks): GazeRatio {
        val (left, right) = if (eye.cornerA.x <= eye.cornerB.x) eye.cornerA to eye.cornerB else eye.cornerB to eye.cornerA
        val axis = right - left
        val width = axis.length
        if (width < 1e-6f) return GazeRatio(0.5f, 0.5f, confident = false)

        val horizontal = ((eye.iris - left) dot axis) / (width * width)

        val normal = Point2(-axis.y / width, axis.x / width) // perpendiculaire unitaire
        val lidSpan = (eye.lowerLid - eye.upperLid) dot normal
        val openness = kotlin.math.abs(lidSpan) / width
        val vertical = if (kotlin.math.abs(lidSpan) < 1e-6f) 0.5f else ((eye.iris - eye.upperLid) dot normal) / lidSpan

        val confident = openness >= MIN_EYE_OPENNESS &&
            horizontal in -0.1f..1.1f && vertical in -0.3f..1.3f
        return GazeRatio(vertical, horizontal, confident)
    }

    /** Moyenne des deux yeux. Si un seul œil est fiable, on garde celui-là. */
    fun combine(a: GazeRatio, b: GazeRatio): GazeRatio = when {
        a.confident && b.confident -> GazeRatio((a.vertical + b.vertical) / 2f, (a.horizontal + b.horizontal) / 2f, true)
        a.confident -> a
        b.confident -> b
        else -> GazeRatio((a.vertical + b.vertical) / 2f, (a.horizontal + b.horizontal) / 2f, false)
    }

    /**
     * Angles d'Euler (degrés) depuis une matrice de transformation 4x4 en ordre colonne
     * (format de `facialTransformationMatrixes` de MediaPipe).
     */
    fun headPoseFromMatrix(m: FloatArray): HeadPose {
        require(m.size >= 16)
        fun r(row: Int, col: Int) = m[col * 4 + row]
        val pitch = atan2(r(2, 1), r(2, 2))
        val yaw = asin((-r(2, 0)).coerceIn(-1f, 1f))
        val roll = atan2(r(1, 0), r(0, 0))
        return HeadPose(Math.toDegrees(pitch.toDouble()).toFloat(), Math.toDegrees(yaw.toDouble()).toFloat(), Math.toDegrees(roll.toDouble()).toFloat())
    }
}

/**
 * Compense les petits mouvements de tête en mode regard :
 * regard corrigé = regard mesuré − k × (pose actuelle − pose neutre).
 *
 * Les coefficients k sont mesurés pendant la calibration (étapes « fixez le point et bougez
 * légèrement la tête »), ce qui évite de deviner les conventions de signe de l'appareil.
 *
 * @param maxHeadDeviationDeg au-delà, la tête a trop bougé pour que le regard soit fiable.
 */
class GazeCompensator(
    private val calibration: Calibration,
    private val maxHeadDeviationDeg: Float = 15f,
) {
    fun compensate(timestampMs: Long, gaze: GazeRatio, pose: HeadPose?, faceCount: Int): PoseSample {
        var v = gaze.vertical
        var h = gaze.horizontal
        var confident = gaze.confident
        if (pose != null) {
            val dPitch = pose.pitch - calibration.neutralHeadPose.vertical
            val dYaw = pose.yaw - calibration.neutralHeadPose.horizontal
            v -= calibration.compensationVertical * dPitch
            h -= calibration.compensationHorizontal * dYaw
            if (kotlin.math.abs(dPitch) > maxHeadDeviationDeg || kotlin.math.abs(dYaw) > maxHeadDeviationDeg) confident = false
        }
        return PoseSample(timestampMs, v, h, faceCount, confident)
    }
}
