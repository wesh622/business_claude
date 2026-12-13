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
    /** Gestes personnalisés (Premium) : remplace le mapping standard quand non nul. */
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

    fun mapping(isPremium: Boolean): Map<Direction, Command> {
        val custom = customMapping
        if (isPremium && custom != null) return custom
        val base = DetectorConfig.DEFAULT_MAPPING.toMutableMap()
        if (invertVertical) {
            base[Direction.UP] = Command.NEXT_VIDEO
            base[Direction.DOWN] = Command.PREVIOUS_VIDEO
        }
        return base.filterValues { it in enabledCommands }
    }

    fun triggerRatio(): Float = (0.85f - 0.5f * sensitivity.coerceIn(0f, 1f))

    fun detectorConfig(mode: TrackingMode, isPremium: Boolean) = DetectorConfig(
        deadZone = if (mode == TrackingMode.HEAD) headDeadZoneDeg else gazeDeadZone,
        triggerRatio = triggerRatio(),
        minHoldMs = minHoldMs,
        cooldownMs = cooldownMs,
        mapping = mapping(isPremium),
        ignoreMultipleFaces = ignoreMultipleFaces,
    )

    companion object {
        const val MIN_FPS = 5
        const val MAX_FPS = 15
    }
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

    fun encodeMapping(mapping: Map<Direction, Command>): String =
        mapping.entries.joinToString(",") { "${it.key.name}:${it.value.name}" }

    fun decodeMapping(text: String?): Map<Direction, Command>? = runCatching {
        if (text.isNullOrBlank()) return null
        text.split(",").associate { entry ->
            val (d, c) = entry.split(":")
            Direction.valueOf(d) to Command.valueOf(c)
        }
    }.getOrNull()

    private fun AxisPoint.enc() = "$vertical,$horizontal"
    private fun String.dec(): AxisPoint = split(",").let { AxisPoint(it[0].toFloat(), it[1].toFloat()) }
}
