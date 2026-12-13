package com.headscroll.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Surveille la fiabilité du mode regard et décide du retour automatique au mode tête (§13).
 * Bascule si plus de [fallbackRatio] des mesures sont non fiables sur [windowMs].
 */
class ConfidenceMonitor(
    private val windowMs: Long = 2_000,
    private val fallbackRatio: Float = 0.5f,
) {
    private val samples = ArrayDeque<Pair<Long, Boolean>>()

    /** Ajoute une mesure ; retourne vrai s'il faut passer en mode tête. */
    fun record(timestampMs: Long, confident: Boolean): Boolean {
        samples.addLast(timestampMs to confident)
        while (samples.isNotEmpty() && timestampMs - samples.first().first > windowMs) samples.removeFirst()
        val span = samples.last().first - samples.first().first
        if (span < windowMs * 3 / 4) return false // pas encore assez de recul
        val bad = samples.count { !it.second }
        return bad.toFloat() / samples.size > fallbackRatio
    }

    fun reset() = samples.clear()
}

/** Limite d'usage quotidienne pour la version gratuite. Désactivée par défaut (§7). */
data class UsageState(val day: LocalDate, val usedMs: Long)

class DailyUsageLimiter(
    /** null = illimité. */
    private val limitMinutes: Int?,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    fun record(state: UsageState?, nowMs: Long, elapsedMs: Long): UsageState {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val base = if (state == null || state.day != today) UsageState(today, 0) else state
        return base.copy(usedMs = base.usedMs + elapsedMs.coerceAtLeast(0))
    }

    fun isExhausted(state: UsageState?, nowMs: Long, isPremium: Boolean): Boolean {
        if (isPremium || limitMinutes == null || state == null) return false
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        return state.day == today && state.usedMs >= limitMinutes * 60_000L
    }

    fun remainingMs(state: UsageState?, nowMs: Long): Long? {
        limitMinutes ?: return null
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val used = if (state?.day == today) state.usedMs else 0
        return (limitMinutes * 60_000L - used).coerceAtLeast(0)
    }
}

/** Interrupteurs de fonctionnalités décidés à la compilation. */
object FeatureFlags {
    /** Limite quotidienne de la version gratuite : code prêt, désactivé (§7). */
    const val FREE_DAILY_LIMIT_ENABLED = false
    const val FREE_DAILY_LIMIT_MINUTES = 30
}

/** Geste à simuler, en pixels écran. */
sealed interface GesturePlan {
    data class Swipe(val from: Point2, val to: Point2, val durationMs: Long) : GesturePlan
    data class Tap(val at: Point2, val durationMs: Long) : GesturePlan

    /** Deux taps rapprochés au même endroit (« J'aime »). */
    data class DoubleTap(val at: Point2, val tapMs: Long, val gapMs: Long) : GesturePlan

    /** Appui maintenu jusqu'à relâchement explicite. */
    data class Hold(val at: Point2) : GesturePlan
}

/**
 * Coordonnées des gestes, calculées selon la taille de l'écran (§4.3).
 * Les gestes restent génériques (swipe, tap, appui long) et ne dépendent d'aucun élément de l'interface
 * des applications (§13). On évite les bords (gestes système) et la colonne de boutons à droite.
 */
object GestureGeometry {
    fun planFor(command: Command, widthPx: Int, heightPx: Int): GesturePlan {
        val w = widthPx.toFloat()
        val h = heightPx.toFloat()
        val centerX = w * 0.45f
        return when (command) {
            Command.NEXT_VIDEO -> GesturePlan.Swipe(Point2(centerX, h * 0.70f), Point2(centerX, h * 0.25f), 200)
            Command.PREVIOUS_VIDEO -> GesturePlan.Swipe(Point2(centerX, h * 0.30f), Point2(centerX, h * 0.75f), 200)
            Command.PLAY_PAUSE -> GesturePlan.Tap(Point2(w * 0.5f, h * 0.45f), 40)
            Command.FAST_FORWARD -> GesturePlan.Hold(Point2(w * 0.78f, h * 0.5f))
            Command.LIKE -> GesturePlan.DoubleTap(Point2(w * 0.5f, h * 0.45f), tapMs = 40, gapMs = 90)
        }
    }
}

/** Application compatible (liste extensible via assets/compatible_apps.json, §2). */
data class CompatibleApp(val packageName: String, val label: String)

class AppCatalog(
    val apps: List<CompatibleApp>,
    /** Fenêtres transitoires qui ne changent pas l'app « au premier plan » (volet de notifications, clavier…). */
    private val transientPackages: Set<String>,
) {
    fun isCompatible(packageName: String?, disabledPackages: Set<String>): Boolean =
        packageName != null && apps.any { it.packageName == packageName } && packageName !in disabledPackages

    fun isTransient(packageName: String?): Boolean = packageName == null || packageName in transientPackages

    fun labelOf(packageName: String?): String? = apps.firstOrNull { it.packageName == packageName }?.label
}
