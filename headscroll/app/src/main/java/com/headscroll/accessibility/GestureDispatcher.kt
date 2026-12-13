package com.headscroll.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.headscroll.core.DetectorEvent
import com.headscroll.core.GestureGeometry
import com.headscroll.core.GesturePlan
import com.headscroll.core.Point2

/**
 * Transforme les commandes en gestes (swipe, tap, appui long) avec dispatchGesture().
 * Tout est exécuté sur le thread principal.
 *
 * Appui long de durée inconnue (accélération tant que la tête reste tournée) : on enchaîne des
 * segments de [HOLD_SEGMENT_MS] avec StrokeDescription.continueStroke (API 26+), le doigt virtuel
 * restant posé entre deux segments, jusqu'au relâchement.
 */
class GestureDispatcher(private val service: AccessibilityService) {
    private val main = Handler(Looper.getMainLooper())

    private var holdStroke: GestureDescription.StrokeDescription? = null
    private var holdPoint: Point2? = null
    private var holdSegment = 0
    private var holdActive = false

    /** Incrémenté à chaque nouvel appui : ignore les rappels d'un appui précédent. */
    private var holdGeneration = 0

    fun handle(event: DetectorEvent) {
        main.post {
            when (event) {
                is DetectorEvent.Triggered -> perform(event)
                is DetectorEvent.HoldReleased -> releaseHoldNow()
            }
        }
    }

    fun releaseHold() {
        main.post { releaseHoldNow() }
    }

    private fun perform(event: DetectorEvent.Triggered) {
        val (w, h) = screenSize()
        when (val plan = GestureGeometry.planFor(event.command, w, h)) {
            is GesturePlan.Swipe -> {
                releaseHoldNow()
                val path = Path().apply {
                    moveTo(plan.from.x, plan.from.y)
                    lineTo(plan.to.x, plan.to.y)
                }
                dispatch(GestureDescription.StrokeDescription(path, 0, plan.durationMs))
            }
            is GesturePlan.Tap -> {
                releaseHoldNow()
                val path = Path().apply { moveTo(plan.at.x, plan.at.y) }
                dispatch(GestureDescription.StrokeDescription(path, 0, plan.durationMs))
            }
            is GesturePlan.DoubleTap -> {
                releaseHoldNow()
                val first = GestureDescription.StrokeDescription(Path().apply { moveTo(plan.at.x, plan.at.y) }, 0, plan.tapMs)
                val second = GestureDescription.StrokeDescription(
                    Path().apply { moveTo(plan.at.x, plan.at.y) },
                    plan.tapMs + plan.gapMs,
                    plan.tapMs,
                )
                dispatchStrokes(listOf(first, second))
            }
            is GesturePlan.Hold -> beginHold(plan.at)
        }
    }

    private fun beginHold(at: Point2) {
        releaseHoldNow()
        holdActive = true
        holdPoint = at
        holdSegment = 0
        val generation = ++holdGeneration
        val stroke = GestureDescription.StrokeDescription(segmentPath(at, 0), 0, HOLD_SEGMENT_MS, true)
        holdStroke = stroke
        dispatch(stroke, onCompleted = { continueHold(generation) }, onCancelled = { abandonHold(generation) })
    }

    private fun continueHold(generation: Int) {
        if (!holdActive || generation != holdGeneration) return
        val previous = holdStroke ?: return
        val at = holdPoint ?: return
        holdSegment++
        if (holdSegment * HOLD_SEGMENT_MS >= MAX_HOLD_MS) { // sécurité : jamais d'appui infini
            releaseHoldNow()
            return
        }
        val next = previous.continueStroke(segmentPath(at, holdSegment), 0, HOLD_SEGMENT_MS, true)
        holdStroke = next
        dispatch(next, onCompleted = { continueHold(generation) }, onCancelled = { abandonHold(generation) })
    }

    private fun releaseHoldNow() {
        if (!holdActive) return
        holdActive = false
        val previous = holdStroke
        val at = holdPoint
        holdStroke = null
        holdPoint = null
        if (previous != null && at != null) {
            // Dernier segment très court sans « willContinue » : le doigt virtuel se lève.
            val end = previous.continueStroke(segmentPath(at, holdSegment + 1), 0, 1, false)
            dispatch(end)
        }
    }

    private fun abandonHold(generation: Int) {
        if (generation != holdGeneration) return
        holdActive = false
        holdStroke = null
        holdPoint = null
    }

    /**
     * Chemin d'un segment d'appui : un déplacement d'1 px (bien en dessous du seuil de « swipe »),
     * alterné pour que chaque segment démarre là où le précédent s'arrête (exigé par continueStroke).
     */
    private fun segmentPath(at: Point2, index: Int): Path {
        val startX = if (index % 2 == 0) at.x else at.x + 1f
        val endX = if (index % 2 == 0) at.x + 1f else at.x
        return Path().apply {
            moveTo(startX, at.y)
            lineTo(endX, at.y)
        }
    }

    private fun dispatch(
        stroke: GestureDescription.StrokeDescription,
        onCompleted: () -> Unit = {},
        onCancelled: () -> Unit = {},
    ) = dispatchStrokes(listOf(stroke), onCompleted, onCancelled)

    private fun dispatchStrokes(
        strokes: List<GestureDescription.StrokeDescription>,
        onCompleted: () -> Unit = {},
        onCancelled: () -> Unit = {},
    ) {
        val gesture = GestureDescription.Builder().apply { strokes.forEach { addStroke(it) } }.build()
        val accepted = service.dispatchGesture(
            gesture,
            object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) = onCompleted()
                override fun onCancelled(gestureDescription: GestureDescription?) = onCancelled()
            },
            main,
        )
        if (!accepted) {
            Log.w(TAG, "Geste refusé par le système")
            onCancelled()
        }
    }

    private fun screenSize(): Pair<Int, Int> {
        val wm = service.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    private companion object {
        const val TAG = "GestureDispatcher"
        const val HOLD_SEGMENT_MS = 400L
        const val MAX_HOLD_MS = 120_000L
    }
}
