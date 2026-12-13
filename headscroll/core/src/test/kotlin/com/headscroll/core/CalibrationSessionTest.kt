package com.headscroll.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CalibrationSessionTest {
    private var t = 0L

    private fun CalibrationSession.hold(v: Float, h: Float, ms: Long, pose: AxisPoint? = null): CalibrationProgress {
        var last = progress
        val end = t + ms
        while (t < end) {
            last = feed(CalibrationInput(t, AxisPoint(v, h), pose))
            t += 66
        }
        return last
    }

    @Test
    fun `calibration tete complete`() {
        val s = CalibrationSession(CalibrationParams.HEAD)
        s.hold(1f, -1f, 1_700)
        assertEquals(CalibrationStep.UP, s.step)
        s.hold(18f, 0f, 600); s.hold(1f, -1f, 300)
        assertEquals(CalibrationStep.DOWN, s.step)
        s.hold(-22f, 0f, 600); s.hold(1f, -1f, 300)
        s.hold(1f, 24f, 600); s.hold(1f, -1f, 300) // gauche = yaw positif sur cet appareil
        s.hold(1f, -26f, 600)
        assertTrue(s.isDone)

        val cal = assertNotNull(s.result())
        assertEquals(AxisPoint(1f, -1f), cal.neutral)
        assertEquals(18f, cal.up.vertical)
        assertEquals(-26f, cal.right.horizontal)
        assertTrue(cal.validate(8f).isValid)
        assertEquals(-1f, cal.sign(Direction.RIGHT))
    }

    @Test
    fun `position neutre instable - on attend`() {
        val s = CalibrationSession(CalibrationParams.HEAD)
        repeat(40) { i -> s.feed(CalibrationInput(t, AxisPoint(if (i % 2 == 0) 6f else -6f, 0f))); t += 66 }
        assertEquals(CalibrationStep.NEUTRAL, s.step)
    }

    @Test
    fun `mauvais sens et mouvement trop faible signales`() {
        val s = CalibrationSession(CalibrationParams.HEAD)
        s.hold(0f, 0f, 1_700)
        s.hold(20f, 0f, 600); s.hold(0f, 0f, 300) // UP capturé
        assertEquals(CalibrationStep.DOWN, s.step)
        assertEquals(CalibrationHint.WRONG_DIRECTION, s.hold(20f, 0f, 300).hint)
        assertEquals(CalibrationHint.MOVE_MORE, s.hold(-4f, 0f, 300).hint)
        assertEquals(CalibrationStep.DOWN, s.step)
    }

    @Test
    fun `sans visage - pas d avancement`() {
        val s = CalibrationSession(CalibrationParams.HEAD)
        repeat(50) { s.feed(CalibrationInput(t, null)); t += 66 }
        assertEquals(CalibrationHint.NO_FACE, s.progress.hint)
        assertNull(s.result())
    }

    @Test
    fun `mode regard - coefficient de compensation mesure`() {
        val s = CalibrationSession(CalibrationParams.GAZE)
        val still = AxisPoint(0f, 0f)
        s.hold(0.5f, 0.5f, 1_700, still)
        s.hold(0.40f, 0.5f, 600, still); s.hold(0.5f, 0.5f, 300, still)
        s.hold(0.62f, 0.5f, 600, still); s.hold(0.5f, 0.5f, 300, still)
        s.hold(0.5f, 0.38f, 600, still); s.hold(0.5f, 0.5f, 300, still)
        s.hold(0.5f, 0.63f, 600, still); s.hold(0.5f, 0.5f, 300, still)
        assertEquals(CalibrationStep.HEAD_TURN_HORIZONTAL, s.step)
        // Tête tournée de +10° en fixant le centre : le ratio bouge de -0.08 → k = -0.008/°
        s.hold(0.5f, 0.42f, 600, AxisPoint(0f, 10f)); s.hold(0.5f, 0.5f, 300, still)
        assertEquals(CalibrationStep.HEAD_TURN_VERTICAL, s.step)
        s.skipCurrentStep()
        val cal = assertNotNull(s.result())
        assertEquals(-0.008f, cal.compensationHorizontal, 1e-4f)
        assertEquals(0f, cal.compensationVertical)

        // La compensation annule l'effet du mouvement de tête.
        val c = GazeCompensator(cal)
        val sample = c.compensate(0, GazeRatio(0.5f, 0.42f, true), HeadPose(0f, 10f, 0f), 1)
        assertEquals(0.5f, sample.horizontal, 1e-4f)
    }
}
