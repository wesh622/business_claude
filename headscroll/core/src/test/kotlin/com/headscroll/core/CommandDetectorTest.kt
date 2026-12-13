package com.headscroll.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Simule une caméra à 15 i/s (une image toutes les 66 ms). */
private class Sim(
    calibration: Calibration = Calibration.DEFAULT_HEAD,
    config: DetectorConfig = DetectorConfig(),
    private val smooth: Boolean = false,
) {
    val detector = CommandDetector(calibration, config)
    private val smoother = PoseSmoother.forHead()
    var t = 0L
    val events = mutableListOf<DetectorEvent>()

    fun hold(vertical: Float, horizontal: Float, durationMs: Long, faces: Int = 1): Sim {
        val end = t + durationMs
        while (t < end) {
            frame(vertical, horizontal, faces)
        }
        return this
    }

    fun frame(vertical: Float, horizontal: Float, faces: Int = 1, stepMs: Long = 66) {
        val raw = if (faces == 0) PoseSample.noFace(t) else PoseSample(t, vertical, horizontal, faces)
        val sample = if (smooth) smoother.smooth(raw) else raw
        events += detector.process(sample)
        t += stepMs
    }

    fun neutral(ms: Long = 300) = hold(0f, 0f, ms)
    fun down(ms: Long) = hold(-20f, 0f, ms)
    fun up(ms: Long) = hold(20f, 0f, ms)
    fun right(ms: Long) = hold(0f, 25f, ms)
    fun left(ms: Long) = hold(0f, -25f, ms)

    val commands get() = events.filterIsInstance<DetectorEvent.Triggered>().map { it.command }
}

class CommandDetectorTest {

    @Test
    fun `tete vers le bas declenche video suivante une seule fois`() {
        val sim = Sim().neutral().down(1_000).neutral()
        assertEquals(listOf(Command.NEXT_VIDEO), sim.commands)
    }

    @Test
    fun `les quatre directions donnent les quatre commandes`() {
        val sim = Sim()
        sim.neutral().down(300).neutral(700)
        sim.up(300).neutral(700)
        sim.left(300).neutral(700)
        sim.right(300).neutral(700)
        assertEquals(
            listOf(Command.NEXT_VIDEO, Command.PREVIOUS_VIDEO, Command.PLAY_PAUSE, Command.FAST_FORWARD),
            sim.commands,
        )
    }

    @Test
    fun `position maintenue longtemps ne redeclenche pas (hysteresis)`() {
        val sim = Sim().neutral().down(5_000)
        assertEquals(1, sim.commands.size)
    }

    @Test
    fun `mouvement trop bref ignore (duree minimale)`() {
        val sim = Sim().neutral()
        sim.frame(-20f, 0f) // une seule image ≈ 66 ms
        sim.neutral()
        sim.frame(-20f, 0f); sim.frame(-20f, 0f) // ≈ 132 ms < 150 ms
        sim.neutral()
        assertTrue(sim.commands.isEmpty())
    }

    @Test
    fun `cooldown respecte entre deux commandes`() {
        val sim = Sim(config = DetectorConfig(cooldownMs = 1_000))
        sim.neutral()
        sim.down(200) // déclenche vers t ≈ 450
        val firstAt = sim.events.first().timestampMs
        sim.neutral(66) // retour neutre très rapide
        sim.down(1_500) // re-déclenche seulement après le cooldown
        val triggers = sim.events.filterIsInstance<DetectorEvent.Triggered>()
        assertEquals(2, triggers.size)
        assertTrue(triggers[1].timestampMs - firstAt >= 1_000)
    }

    @Test
    fun `pas de redeclenchement sans retour en position neutre`() {
        val sim = Sim().neutral().down(400)
        // Remonte sous le seuil (12,5°) mais reste hors de la zone morte (±10°) : pas de réarmement.
        sim.hold(-11.5f, 0f, 400)
        sim.hold(-11f, 0f, 400)
        sim.down(600)
        assertEquals(1, sim.commands.size)
    }

    @Test
    fun `zone morte - petits mouvements sans effet`() {
        val sim = Sim().neutral()
        for (i in 0 until 200) sim.frame(if (i % 2 == 0) 9f else -9f, if (i % 3 == 0) 9f else -9f)
        assertTrue(sim.commands.isEmpty())
    }

    @Test
    fun `aucune action avant la premiere position neutre`() {
        val sim = Sim().down(1_000)
        assertTrue(sim.commands.isEmpty())
        sim.neutral().down(300)
        assertEquals(listOf(Command.NEXT_VIDEO), sim.commands)
    }

    @Test
    fun `appui long - accelere tant que la tete reste tournee`() {
        val sim = Sim().neutral().right(2_000)
        assertEquals(1, sim.events.size)
        val start = assertIs<DetectorEvent.Triggered>(sim.events[0])
        assertEquals(Command.FAST_FORWARD, start.command)
        assertEquals(Command.FAST_FORWARD, sim.detector.snapshot.holding)

        sim.neutral()
        assertEquals(2, sim.events.size)
        assertIs<DetectorEvent.HoldReleased>(sim.events[1])
    }

    @Test
    fun `appui long relache en sortant du seuil meme sans revenir au neutre`() {
        val sim = Sim().neutral().right(500)
        // Seuil à droite = 25 × 0,6 = 15° ; relâchement = (10 + 15) / 2 = 12,5°. 11° est entre zone morte et relâchement.
        sim.hold(0f, 11f, 300)
        assertIs<DetectorEvent.HoldReleased>(sim.events.last())
        sim.right(500) // pas de nouveau déclenchement sans retour au neutre
        assertEquals(1, sim.commands.size)
    }

    @Test
    fun `visage perdu - aucune action et appui long relache`() {
        val sim = Sim().neutral().right(500)
        sim.hold(0f, 0f, 500, faces = 0)
        assertIs<DetectorEvent.HoldReleased>(sim.events.last())
        sim.hold(-20f, 0f, 500, faces = 0)
        assertEquals(1, sim.commands.size)
    }

    @Test
    fun `plusieurs visages - desactive si option active`() {
        val off = Sim(config = DetectorConfig(ignoreMultipleFaces = true))
        off.neutral().hold(-20f, 0f, 500, faces = 2)
        assertTrue(off.commands.isEmpty())

        val on = Sim(config = DetectorConfig(ignoreMultipleFaces = false))
        on.neutral().hold(-20f, 0f, 500, faces = 2)
        assertEquals(1, on.commands.size)
    }

    @Test
    fun `calibration avec axes inverses`() {
        // Appareil où « droite » donne un yaw négatif et « haut » un pitch négatif.
        val cal = Calibration(
            neutral = AxisPoint(3f, -2f),
            up = AxisPoint(-15f, -2f), down = AxisPoint(21f, -2f),
            left = AxisPoint(3f, 22f), right = AxisPoint(3f, -26f),
        )
        val sim = Sim(calibration = cal)
        sim.hold(3f, -2f, 300)
        sim.hold(-15f, -2f, 300).hold(3f, -2f, 700) // haut
        sim.hold(3f, 22f, 300).hold(3f, -2f, 700) // gauche
        assertEquals(listOf(Command.PREVIOUS_VIDEO, Command.PLAY_PAUSE), sim.commands)
    }

    @Test
    fun `commande desactivee ignoree et inversion haut bas`() {
        val settings = UserSettings(invertVertical = true, enabledCommands = Command.entries.toSet() - Command.PLAY_PAUSE)
        val sim = Sim(config = settings.detectorConfig(TrackingMode.HEAD, isPremium = false))
        sim.neutral().down(300).neutral(700).left(300).neutral(700)
        assertEquals(listOf(Command.PREVIOUS_VIDEO), sim.commands)
    }

    @Test
    fun `trou dans le flux d images - le mouvement repart de zero`() {
        val sim = Sim().neutral()
        sim.frame(-20f, 0f)
        sim.frame(-20f, 0f, stepMs = 2_000) // gros trou (ex. caméra en pause)
        sim.frame(-20f, 0f)
        // Après le trou, il faut à nouveau 150 ms de mouvement continu.
        assertTrue(sim.commands.isEmpty())
        sim.down(300)
        assertEquals(1, sim.commands.size)
    }

    @Test
    fun `visionnage normal - pas de faux declenchement sur 5 minutes`() {
        // Petits mouvements naturels : dérive lente + bruit de mesure, avec le lissage réel.
        val rnd = Random(42)
        val sim = Sim(smooth = true)
        var driftV = 0f
        var driftH = 0f
        val frames = 5 * 60 * 15
        repeat(frames) {
            driftV = (driftV + rnd.nextFloat() * 0.6f - 0.3f).coerceIn(-6f, 6f)
            driftH = (driftH + rnd.nextFloat() * 0.6f - 0.3f).coerceIn(-6f, 6f)
            val noise = { (rnd.nextFloat() - 0.5f) * 6f } // ±3° de bruit ML Kit
            sim.frame(driftV + noise(), driftH + noise())
        }
        assertEquals(0, sim.commands.size)
    }

    @Test
    fun `latence - declenchement en moins de 300 ms avec lissage`() {
        val sim = Sim(smooth = true).neutral(1_000)
        val moveStart = sim.t
        sim.down(600)
        val trigger = sim.events.filterIsInstance<DetectorEvent.Triggered>().single()
        assertTrue(trigger.timestampMs - moveStart < 300, "latence = ${trigger.timestampMs - moveStart} ms")
    }

    @Test
    fun `reconfigure relache un appui long`() {
        val sim = Sim().neutral().right(500)
        val released = sim.detector.reconfigure(Calibration.DEFAULT_HEAD, DetectorConfig(), sim.t)
        assertIs<DetectorEvent.HoldReleased>(released.single())
    }
}
