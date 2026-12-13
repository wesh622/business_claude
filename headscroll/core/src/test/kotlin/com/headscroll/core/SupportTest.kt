package com.headscroll.core

import java.time.ZoneOffset
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GazeMathTest {
    private fun eye(irisX: Float, irisY: Float, mirrored: Boolean = false) = EyeLandmarks(
        cornerA = if (mirrored) Point2(1f, 0.5f) else Point2(0f, 0.5f),
        cornerB = if (mirrored) Point2(0f, 0.5f) else Point2(1f, 0.5f),
        upperLid = Point2(0.5f, 0.35f),
        lowerLid = Point2(0.5f, 0.65f),
        iris = Point2(irisX, irisY),
    )

    @Test
    fun `iris centre donne 0,5`() {
        val r = GazeMath.eyeRatio(eye(0.5f, 0.5f))
        assertEquals(0.5f, r.horizontal, 1e-5f)
        assertEquals(0.5f, r.vertical, 1e-5f)
        assertTrue(r.confident)
    }

    @Test
    fun `ordre des coins sans effet - meme convention pour les deux yeux`() {
        assertEquals(GazeMath.eyeRatio(eye(0.7f, 0.4f)), GazeMath.eyeRatio(eye(0.7f, 0.4f, mirrored = true)))
    }

    @Test
    fun `oeil ferme non fiable`() {
        val closed = eye(0.5f, 0.5f).copy(upperLid = Point2(0.5f, 0.49f), lowerLid = Point2(0.5f, 0.51f))
        assertFalse(GazeMath.eyeRatio(closed).confident)
    }

    @Test
    fun `combine garde l oeil fiable`() {
        val good = GazeRatio(0.4f, 0.6f, true)
        val bad = GazeRatio(0.9f, 0.1f, false)
        assertEquals(good, GazeMath.combine(good, bad))
        assertEquals(GazeRatio(0.45f, 0.55f, true), GazeMath.combine(good, GazeRatio(0.5f, 0.5f, true)))
    }

    @Test
    fun `angles depuis matrice de rotation`() {
        val a = Math.toRadians(20.0)
        // Rotation autour de Y (yaw), ordre colonne.
        val m = floatArrayOf(
            cos(a).toFloat(), 0f, (-sin(a)).toFloat(), 0f,
            0f, 1f, 0f, 0f,
            sin(a).toFloat(), 0f, cos(a).toFloat(), 0f,
            0f, 0f, 0f, 1f,
        )
        val pose = GazeMath.headPoseFromMatrix(m)
        assertEquals(20f, pose.yaw, 0.01f)
        assertEquals(0f, pose.pitch, 0.01f)
    }
}

class FiltersTest {
    @Test
    fun `moyenne glissante`() {
        val f = MovingAverageFilter(3)
        f.filter(3f); f.filter(6f)
        assertEquals(5f, f.filter(6f))
        assertEquals(8f, f.filter(12f))
    }

    @Test
    fun `kalman converge et lisse`() {
        val f = KalmanFilter1D(processNoise = 3f, measurementNoise = 3f)
        f.filter(0f)
        var v = 0f
        repeat(20) { v = f.filter(10f) }
        assertEquals(10f, v, 0.01f)
    }

    @Test
    fun `smoother reinitialise sur perte du visage`() {
        val s = PoseSmoother.forHead()
        s.smooth(PoseSample(0, 0f, 0f))
        s.smooth(PoseSample.noFace(66))
        assertEquals(20f, s.smooth(PoseSample(132, 20f, 0f)).vertical) // pas de traînée de l'ancienne valeur
    }
}

class SupportTest {
    @Test
    fun `bascule en mode tete si regard peu fiable`() {
        val m = ConfidenceMonitor(windowMs = 2_000)
        var t = 0L
        var fallback = false
        repeat(60) { i -> fallback = m.record(t, i % 4 == 0); t += 66 } // 75 % non fiable
        assertTrue(fallback)

        val ok = ConfidenceMonitor(windowMs = 2_000)
        t = 0
        repeat(60) { i -> fallback = ok.record(t, i % 5 != 0); t += 66 } // 20 % non fiable
        assertFalse(fallback)
    }

    @Test
    fun `limite quotidienne`() {
        val limiter = DailyUsageLimiter(limitMinutes = 1, zone = ZoneOffset.UTC)
        val day1 = 1_700_000_000_000L
        var state = limiter.record(null, day1, 50_000)
        assertFalse(limiter.isExhausted(state, day1, isPremium = false))
        state = limiter.record(state, day1, 20_000)
        assertTrue(limiter.isExhausted(state, day1, isPremium = false))
        assertFalse(limiter.isExhausted(state, day1, isPremium = true))
        val nextDay = day1 + 86_400_000L
        assertFalse(limiter.isExhausted(state, nextDay, isPremium = false))
        assertEquals(10_000, limiter.record(state, nextDay, 10_000).usedMs)

        val unlimited = DailyUsageLimiter(null)
        assertFalse(unlimited.isExhausted(state, day1, false))
        assertNull(unlimited.remainingMs(state, day1))
    }

    @Test
    fun `gestes calcules selon l ecran`() {
        val swipe = assertIs<GesturePlan.Swipe>(GestureGeometry.planFor(Command.NEXT_VIDEO, 1080, 2400))
        assertTrue(swipe.from.y > swipe.to.y, "suivante = swipe vers le haut")
        val back = assertIs<GesturePlan.Swipe>(GestureGeometry.planFor(Command.PREVIOUS_VIDEO, 1080, 2400))
        assertTrue(back.from.y < back.to.y)
        val hold = assertIs<GesturePlan.Hold>(GestureGeometry.planFor(Command.FAST_FORWARD, 1080, 2400))
        assertTrue(hold.at.x > 540, "moitié droite")
        assertIs<GesturePlan.Tap>(GestureGeometry.planFor(Command.PLAY_PAUSE, 1080, 2400))
        val like = assertIs<GesturePlan.DoubleTap>(GestureGeometry.planFor(Command.LIKE, 1080, 2400))
        assertTrue(like.gapMs in 40..250, "assez rapproché pour un double tap")
    }

    @Test
    fun `catalogue d applications`() {
        val cat = AppCatalog(listOf(CompatibleApp("com.zhiliaoapp.musically", "TikTok")), setOf("com.android.systemui"))
        assertTrue(cat.isCompatible("com.zhiliaoapp.musically", emptySet()))
        assertFalse(cat.isCompatible("com.zhiliaoapp.musically", setOf("com.zhiliaoapp.musically")))
        assertFalse(cat.isCompatible("com.whatsapp", emptySet()))
        assertTrue(cat.isTransient("com.android.systemui"))
    }

    @Test
    fun `statut premium`() {
        fun p(id: String, status: PurchaseStatus = PurchaseStatus.PURCHASED, renew: Boolean = true) =
            PurchaseRecord(listOf(id), status, true, renew, "token-$id")
        assertEquals(PremiumStatus.FREE, Entitlements.resolve(emptyList()))
        assertEquals(PremiumSource.LIFETIME, Entitlements.resolve(listOf(p(Products.PREMIUM_LIFETIME))).source)
        val cancelled = Entitlements.resolve(listOf(p(Products.PREMIUM_MONTHLY, renew = false)))
        assertTrue(cancelled.isPremium && cancelled.subscriptionCancelled)
        val pending = Entitlements.resolve(listOf(p(Products.PREMIUM_MONTHLY, PurchaseStatus.PENDING)))
        assertFalse(pending.isPremium)
        assertTrue(pending.hasPendingPurchase)
    }

    @Test
    fun `reglages - regard reserve au premium, gestes personnalises pour tous`() {
        val s = UserSettings(mode = TrackingMode.GAZE, customMapping = mapOf(Direction.UP to Command.PLAY_PAUSE))
        assertEquals(TrackingMode.HEAD, s.effectiveMode(isPremium = false))
        assertEquals(TrackingMode.GAZE, s.effectiveMode(isPremium = true))
        assertEquals(mapOf(Direction.UP to Command.PLAY_PAUSE), s.mapping())
        assertEquals(DetectorConfig.DEFAULT_MAPPING, UserSettings().mapping())
        assertEquals(10, s.copy(batterySaver = true).effectiveFps)
    }

    @Test
    fun `reglages - changer l action d une direction`() {
        val inverted = UserSettings(invertVertical = true)
        val s = inverted.withMapping(Direction.LEFT, Command.LIKE)
        assertEquals(Command.NEXT_VIDEO, s.mapping()[Direction.UP], "part du mapping actuel (inversé)")
        assertEquals(Command.LIKE, s.mapping()[Direction.LEFT])
        val none = s.withMapping(Direction.RIGHT, null)
        assertFalse(Direction.RIGHT in none.mapping())
        assertEquals(MappingPresets.STANDARD, none.withPreset(MappingPresets.STANDARD).mapping())
    }

    @Test
    fun `codecs - mapping vide et valeurs inconnues`() {
        assertEquals(emptyMap(), Codecs.decodeMapping(Codecs.encodeMapping(emptyMap())))
        assertEquals(null, Codecs.decodeMapping(null))
        assertEquals(mapOf(Direction.UP to Command.LIKE), Codecs.decodeMapping("UP:LIKE,DOWN:TELEPORT"))
        val m = MappingPresets.SCROLL_AND_LIKE
        assertEquals(m, Codecs.decodeMapping(Codecs.encodeMapping(m)))
    }

    @Test
    fun `codecs aller retour`() {
        val cal = Calibration.DEFAULT_GAZE.copy(compensationHorizontal = -0.008f, neutralHeadPose = AxisPoint(2f, -3f))
        assertEquals(cal, Codecs.decodeCalibration(Codecs.encodeCalibration(cal)))
        assertNull(Codecs.decodeCalibration("n'importe quoi"))
        val map = DetectorConfig.DEFAULT_MAPPING
        assertEquals(map, Codecs.decodeMapping(Codecs.encodeMapping(map)))
    }
}
