package com.headscroll.core

/** Direction d'un mouvement (de la tête ou du regard), du point de vue de l'utilisateur. */
enum class Direction {
    UP, DOWN, LEFT, RIGHT;

    val isVertical: Boolean get() = this == UP || this == DOWN

    val opposite: Direction
        get() = when (this) {
            UP -> DOWN
            DOWN -> UP
            LEFT -> RIGHT
            RIGHT -> LEFT
        }
}

/** Action envoyée à l'application de vidéos. */
enum class Command(
    /** Vrai si la commande est maintenue tant que la position est tenue (appui long). */
    val isHold: Boolean,
) {
    NEXT_VIDEO(false),
    PREVIOUS_VIDEO(false),
    PLAY_PAUSE(false),
    FAST_FORWARD(true),

    /** Double tap au centre : « J'aime » sur TikTok, Reels et Shorts. */
    LIKE(false),
}

val Command.labelFr: String
    get() = when (this) {
        Command.NEXT_VIDEO -> "Vidéo suivante"
        Command.PREVIOUS_VIDEO -> "Vidéo précédente"
        Command.PLAY_PAUSE -> "Pause / lecture"
        Command.FAST_FORWARD -> "Accélérer ×2 (maintenu)"
        Command.LIKE -> "J'aime (double tap)"
    }

enum class TrackingMode { HEAD, GAZE }

/** Point sur les deux axes de mesure (degrés pour la tête, ratio pour le regard). */
data class AxisPoint(val vertical: Float, val horizontal: Float) {
    operator fun minus(other: AxisPoint) = AxisPoint(vertical - other.vertical, horizontal - other.horizontal)

    fun along(direction: Direction): Float = if (direction.isVertical) vertical else horizontal

    companion object {
        val ZERO = AxisPoint(0f, 0f)
    }
}

/**
 * Une mesure issue de la caméra, déjà convertie en valeurs « vertical / horizontal ».
 *
 * @param faceCount nombre de visages détectés (0 = aucun visage : aucune action).
 * @param confident faux si la mesure n'est pas fiable (yeux fermés, iris hors limites…).
 */
data class PoseSample(
    val timestampMs: Long,
    val vertical: Float,
    val horizontal: Float,
    val faceCount: Int = 1,
    val confident: Boolean = true,
) {
    val point: AxisPoint get() = AxisPoint(vertical, horizontal)

    companion object {
        fun noFace(timestampMs: Long) = PoseSample(timestampMs, 0f, 0f, faceCount = 0, confident = false)
    }
}
