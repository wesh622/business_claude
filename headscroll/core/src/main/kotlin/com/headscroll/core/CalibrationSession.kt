package com.headscroll.core

import kotlin.math.abs
import kotlin.math.sign

/** Étapes de la calibration guidée. */
enum class CalibrationStep {
    NEUTRAL,
    UP,
    DOWN,
    LEFT,
    RIGHT,

    /** Mode regard : fixer le point central et tourner légèrement la tête (compensation horizontale). */
    HEAD_TURN_HORIZONTAL,

    /** Mode regard : fixer le point central et hocher légèrement la tête (compensation verticale). */
    HEAD_TURN_VERTICAL,
    DONE;

    val direction: Direction?
        get() = when (this) {
            UP -> Direction.UP
            DOWN -> Direction.DOWN
            LEFT -> Direction.LEFT
            RIGHT -> Direction.RIGHT
            else -> null
        }
}

enum class CalibrationHint { NONE, NO_FACE, HOLD_STILL, MOVE_MORE, WRONG_DIRECTION, RETURN_TO_NEUTRAL, KEEP_HOLDING }

data class CalibrationProgress(
    val step: CalibrationStep,
    /** Avancement de l'étape en cours, de 0 à 1. */
    val stepProgress: Float,
    val hint: CalibrationHint,
)

/**
 * Une mesure pour la calibration.
 * @param point valeur du signal calibré (angles de tête, ou ratios de regard non compensés) ; null si pas de visage fiable.
 * @param headPose pitch/yaw de la tête en degrés (mode regard uniquement, pour la compensation).
 */
data class CalibrationInput(val timestampMs: Long, val point: AxisPoint?, val headPose: AxisPoint? = null)

data class CalibrationParams(
    val neutralDurationMs: Long,
    val stabilityRange: Float,
    val minAmplitude: Float,
    val holdMs: Long = 400,
    val headTurnMinDeg: Float = 6f,
    val includeHeadCompensation: Boolean = false,
) {
    companion object {
        val HEAD = CalibrationParams(neutralDurationMs = 1500, stabilityRange = 4f, minAmplitude = 8f)
        val GAZE = CalibrationParams(
            neutralDurationMs = 1500,
            stabilityRange = 0.05f,
            minAmplitude = 0.04f,
            includeHeadCompensation = true,
        )

        fun forMode(mode: TrackingMode) = if (mode == TrackingMode.HEAD) HEAD else GAZE
    }
}

/**
 * Machine à états de la calibration (§5) : position neutre, puis chaque mouvement une fois.
 * Pure Kotlin, pilotée par [feed] ; l'interface affiche [progress].
 */
class CalibrationSession(private val params: CalibrationParams) {
    private val steps: List<CalibrationStep> = buildList {
        addAll(listOf(CalibrationStep.NEUTRAL, CalibrationStep.UP, CalibrationStep.DOWN, CalibrationStep.LEFT, CalibrationStep.RIGHT))
        if (params.includeHeadCompensation) {
            add(CalibrationStep.HEAD_TURN_HORIZONTAL)
            add(CalibrationStep.HEAD_TURN_VERTICAL)
        }
        add(CalibrationStep.DONE)
    }
    private var stepIndex = 0
    private val window = ArrayList<CalibrationInput>()
    private var awaitingReturn = false

    private var neutral: AxisPoint? = null
    private var neutralHeadPose: AxisPoint? = null
    private val captured = mutableMapOf<Direction, AxisPoint>()
    private var compensationH = 0f
    private var compensationV = 0f

    var progress = CalibrationProgress(CalibrationStep.NEUTRAL, 0f, CalibrationHint.NONE)
        private set

    val step: CalibrationStep get() = steps[stepIndex]

    /** Position neutre mesurée (null tant que l'étape NEUTRAL n'est pas terminée). */
    val neutralPoint: AxisPoint? get() = neutral
    val isDone: Boolean get() = step == CalibrationStep.DONE

    /** Nombre d'étapes réelles (hors DONE), pour l'affichage « étape 2/5 ». */
    val stepCount: Int get() = steps.size - 1
    val stepNumber: Int get() = stepIndex + 1

    fun feed(input: CalibrationInput): CalibrationProgress {
        if (isDone) return progress
        val point = input.point
        if (point == null) {
            window.clear()
            return update(0f, CalibrationHint.NO_FACE)
        }
        return when (step) {
            CalibrationStep.NEUTRAL -> feedNeutral(input)
            CalibrationStep.UP, CalibrationStep.DOWN, CalibrationStep.LEFT, CalibrationStep.RIGHT -> feedDirection(input, step.direction!!)
            CalibrationStep.HEAD_TURN_HORIZONTAL -> feedHeadTurn(input, horizontal = true)
            CalibrationStep.HEAD_TURN_VERTICAL -> feedHeadTurn(input, horizontal = false)
            CalibrationStep.DONE -> progress
        }
    }

    /** Les étapes de compensation de tête sont facultatives. */
    fun canSkipCurrentStep(): Boolean =
        step == CalibrationStep.HEAD_TURN_HORIZONTAL || step == CalibrationStep.HEAD_TURN_VERTICAL

    fun skipCurrentStep() {
        if (canSkipCurrentStep()) advance()
    }

    fun result(): Calibration? {
        if (!isDone) return null
        val n = neutral ?: return null
        return Calibration(
            neutral = n,
            up = captured.getValue(Direction.UP),
            down = captured.getValue(Direction.DOWN),
            left = captured.getValue(Direction.LEFT),
            right = captured.getValue(Direction.RIGHT),
            neutralHeadPose = neutralHeadPose ?: AxisPoint.ZERO,
            compensationVertical = compensationV,
            compensationHorizontal = compensationH,
        )
    }

    private fun feedNeutral(input: CalibrationInput): CalibrationProgress {
        window += input
        while (window.size > 1 && range(window) > params.stabilityRange) window.removeAt(0)
        val duration = window.last().timestampMs - window.first().timestampMs
        if (duration >= params.neutralDurationMs) {
            neutral = medianPoint(window.mapNotNull { it.point })
            neutralHeadPose = window.mapNotNull { it.headPose }.takeIf { it.isNotEmpty() }?.let(::medianPoint)
            advance()
            return progress
        }
        val hint = if (window.size <= 2) CalibrationHint.HOLD_STILL else CalibrationHint.NONE
        return update(duration.toFloat() / params.neutralDurationMs, hint)
    }

    private fun feedDirection(input: CalibrationInput, direction: Direction): CalibrationProgress {
        val delta = input.point!! - neutral!!
        if (awaitingReturn) {
            if (abs(delta.vertical) < params.minAmplitude / 2 && abs(delta.horizontal) < params.minAmplitude / 2) {
                awaitingReturn = false
            } else {
                return update(0f, CalibrationHint.RETURN_TO_NEUTRAL)
            }
        }
        val main = delta.along(direction)
        val other = if (direction.isVertical) delta.horizontal else delta.vertical
        val oppositeOffset = captured[direction.opposite]?.let { (it - neutral!!).along(direction) }
        val wrongWay = oppositeOffset != null && abs(main) >= params.minAmplitude && sign(main) == sign(oppositeOffset)
        val moving = abs(main) >= params.minAmplitude && abs(main) >= abs(other) && !wrongWay

        if (!moving) {
            window.clear()
            return update(0f, if (wrongWay) CalibrationHint.WRONG_DIRECTION else CalibrationHint.MOVE_MORE)
        }
        window += input
        val held = window.last().timestampMs - window.first().timestampMs
        if (held >= params.holdMs) {
            captured[direction] = medianPoint(window.mapNotNull { it.point })
            awaitingReturn = true
            advance()
            return progress
        }
        return update(held.toFloat() / params.holdMs, CalibrationHint.KEEP_HOLDING)
    }

    private fun feedHeadTurn(input: CalibrationInput, horizontal: Boolean): CalibrationProgress {
        val pose = input.headPose
        val neutralPose = neutralHeadPose
        if (pose == null || neutralPose == null) {
            advance() // pas de pose de tête disponible : pas de compensation
            return progress
        }
        val poseDelta = pose - neutralPose
        if (awaitingReturn) {
            if (abs(poseDelta.vertical) < params.headTurnMinDeg / 2 && abs(poseDelta.horizontal) < params.headTurnMinDeg / 2) {
                awaitingReturn = false
            } else {
                return update(0f, CalibrationHint.RETURN_TO_NEUTRAL)
            }
        }
        val headMove = if (horizontal) poseDelta.horizontal else poseDelta.vertical
        if (abs(headMove) < params.headTurnMinDeg) {
            window.clear()
            return update(0f, CalibrationHint.MOVE_MORE)
        }
        window += input
        val held = window.last().timestampMs - window.first().timestampMs
        if (held >= params.holdMs) {
            val gazeMoves = window.map { (it.point!! - neutral!!).let { d -> if (horizontal) d.horizontal else d.vertical } }
            val headMoves = window.map { (it.headPose!! - neutralPose).let { d -> if (horizontal) d.horizontal else d.vertical } }
            val headMedian = median(headMoves)
            val k = if (abs(headMedian) < params.headTurnMinDeg / 2) 0f else median(gazeMoves) / headMedian
            if (horizontal) compensationH = k else compensationV = k
            awaitingReturn = true
            advance()
            return progress
        }
        return update(held.toFloat() / params.holdMs, CalibrationHint.KEEP_HOLDING)
    }

    private fun advance() {
        window.clear()
        stepIndex = (stepIndex + 1).coerceAtMost(steps.lastIndex)
        progress = CalibrationProgress(step, 0f, if (awaitingReturn) CalibrationHint.RETURN_TO_NEUTRAL else CalibrationHint.NONE)
    }

    private fun update(stepProgress: Float, hint: CalibrationHint): CalibrationProgress {
        progress = CalibrationProgress(step, stepProgress.coerceIn(0f, 1f), hint)
        return progress
    }

    private fun range(inputs: List<CalibrationInput>): Float {
        val points = inputs.mapNotNull { it.point }
        val v = points.maxOf { it.vertical } - points.minOf { it.vertical }
        val h = points.maxOf { it.horizontal } - points.minOf { it.horizontal }
        return maxOf(v, h)
    }

    private fun medianPoint(points: List<AxisPoint>) =
        AxisPoint(median(points.map { it.vertical }), median(points.map { it.horizontal }))

    private fun median(values: List<Float>): Float {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2f
    }
}
