package com.headscroll.core

/** Réglages utilisateur (§6.4). Persistés côté Android avec DataStore. */
data class UserSettings(
    val mode: TrackingMode = TrackingMode.HEAD,
    /** 0 = peu sensible (grand mouvement nécessaire), 1 = très sensible. */
    val sensitivity: Float = 0.5f,
    val headDeadZoneDeg: Float = 10f,
    val gazeDeadZone: Float = 0.03f,
    val cooldownMs: Long = 600,
    val minHoldMs: Long = 150,
    val invertVertical: Boolean = false,
    val enabledCommands: Set<Command> = Command.entries.toSet(),
    /** Gestes choisis par l'utilisateur : remplace le mapping standard quand non nul. */
    val customMapping: Map<Direction, Command>? = null,
    val disabledApps: Set<String> = emptySet(),
    val ignoreMultipleFaces: Boolean = false,
    /** Images analysées par seconde (15 max). */
    val analysisFps: Int = 15,
    /** Mode économie : 10 images/s. */
    val batterySaver: Boolean = false,
) {
    val effectiveFps: Int get() = if (batterySaver) minOf(10, analysisFps) else analysisFps.coerceIn(MIN_FPS, MAX_FPS)

    /** Mode réellement utilisable : le regard est réservé au Premium. */
    fun effectiveMode(isPremium: Boolean): TrackingMode = if (mode == TrackingMode.GAZE && isPremium) TrackingMode.GAZE else TrackingMode.HEAD

    /** Action associée à chaque direction (une direction absente ne fait rien). Mêmes gestes pour la tête et les yeux. */
    fun mapping(): Map<Direction, Command> {
        customMapping?.let { return it }
        val base = DetectorConfig.DEFAULT_MAPPING.toMutableMap()
        if (invertVertical) {
            base[Direction.UP] = Command.NEXT_VIDEO
            base[Direction.DOWN] = Command.PREVIOUS_VIDEO
        }
        return base.filterValues { it in enabledCommands }
    }

    /** Change l'action d'une direction ([command] null = aucune action), à partir du mapping actuel. */
    fun withMapping(direction: Direction, command: Command?): UserSettings {
        val updated = mapping().toMutableMap()
        if (command == null) updated.remove(direction) else updated[direction] = command
        return copy(customMapping = updated)
    }

    /** Applique un préréglage complet (et oublie les anciens réglages « inverser » / commandes désactivées). */
    fun withPreset(preset: Map<Direction, Command>): UserSettings =
        copy(customMapping = preset, invertVertical = false, enabledCommands = Command.entries.toSet())

    fun triggerRatio(): Float = (0.85f - 0.5f * sensitivity.coerceIn(0f, 1f))

    fun detectorConfig(mode: TrackingMode) = DetectorConfig(
        deadZone = if (mode == TrackingMode.HEAD) headDeadZoneDeg else gazeDeadZone,
        triggerRatio = triggerRatio(),
        minHoldMs = minHoldMs,
        cooldownMs = cooldownMs,
        mapping = mapping(),
        ignoreMultipleFaces = ignoreMultipleFaces,
    )

    companion object {
        const val MIN_FPS = 5
        const val MAX_FPS = 15
    }
}

/** Préréglages proposés dans l'écran Réglages. */
object MappingPresets {
    val STANDARD: Map<Direction, Command> = DetectorConfig.DEFAULT_MAPPING

    /** Comme un doigt : tête en haut = vidéo suivante. */
    val INVERTED: Map<Direction, Command> = STANDARD + mapOf(
        Direction.UP to Command.NEXT_VIDEO,
        Direction.DOWN to Command.PREVIOUS_VIDEO,
    )

    /** Défilement seulement : haut/bas, gauche = J'aime, droite = pause. */
    val SCROLL_AND_LIKE: Map<Direction, Command> = mapOf(
        Direction.DOWN to Command.NEXT_VIDEO,
        Direction.UP to Command.PREVIOUS_VIDEO,
        Direction.LEFT to Command.LIKE,
        Direction.RIGHT to Command.PLAY_PAUSE,
    )
}

/** Sérialisation texte simple (stockage DataStore), sans dépendance externe. */
object Codecs {
    private const val CAL_VERSION = "v1"

    fun encodeCalibration(c: Calibration): String = listOf(
        CAL_VERSION,
        c.neutral.enc(), c.up.enc(), c.down.enc(), c.left.enc(), c.right.enc(),
        c.neutralHeadPose.enc(),
        c.compensationVertical.toString(), c.compensationHorizontal.toString(),
    ).joinToString("|")

    fun decodeCalibration(text: String?): Calibration? = runCatching {
        val p = text!!.split("|")
        require(p[0] == CAL_VERSION && p.size == 9)
        Calibration(
            neutral = p[1].dec(), up = p[2].dec(), down = p[3].dec(), left = p[4].dec(), right = p[5].dec(),
            neutralHeadPose = p[6].dec(),
            compensationVertical = p[7].toFloat(), compensationHorizontal = p[8].toFloat(),
        )
    }.getOrNull()

    /** Marqueur d'un mapping vide (toutes les directions sur « aucune action »), distinct de « pas de mapping ». */
    private const val NO_ACTION = "-"

    fun encodeMapping(mapping: Map<Direction, Command>): String =
        if (mapping.isEmpty()) NO_ACTION else mapping.entries.joinToString(",") { "${it.key.name}:${it.value.name}" }

    fun decodeMapping(text: String?): Map<Direction, Command>? = runCatching {
        if (text.isNullOrBlank()) return null
        if (text == NO_ACTION) return emptyMap()
        text.split(",").mapNotNull { entry ->
            val parts = entry.split(":")
            if (parts.size != 2) return@mapNotNull null
            val d = Direction.entries.firstOrNull { it.name == parts[0] } ?: return@mapNotNull null
            val c = Command.entries.firstOrNull { it.name == parts[1] } ?: return@mapNotNull null
            d to c
        }.toMap()
    }.getOrNull()

    private fun AxisPoint.enc() = "$vertical,$horizontal"
    private fun String.dec(): AxisPoint = split(",").let { AxisPoint(it[0].toFloat(), it[1].toFloat()) }
}
