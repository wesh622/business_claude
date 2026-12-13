package com.headscroll.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.headscroll.core.Calibration
import com.headscroll.core.Codecs
import com.headscroll.core.Command
import com.headscroll.core.TrackingMode
import com.headscroll.core.UsageState
import com.headscroll.core.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalDate

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "headscroll")

data class Calibrations(val head: Calibration?, val gaze: Calibration?) {
    fun forMode(mode: TrackingMode): Calibration? = if (mode == TrackingMode.HEAD) head else gaze
}

/** Réglages, calibrations et états persistés localement (aucune synchronisation en ligne). */
class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    private object Keys {
        val MODE = stringPreferencesKey("mode")
        val SENSITIVITY = floatPreferencesKey("sensitivity")
        val HEAD_DEAD_ZONE = floatPreferencesKey("head_dead_zone")
        val GAZE_DEAD_ZONE = floatPreferencesKey("gaze_dead_zone")
        val COOLDOWN = longPreferencesKey("cooldown_ms")
        val MIN_HOLD = longPreferencesKey("min_hold_ms")
        val INVERT = booleanPreferencesKey("invert_vertical")
        val ENABLED_COMMANDS = stringSetPreferencesKey("enabled_commands")
        val CUSTOM_MAPPING = stringPreferencesKey("custom_mapping")
        val DISABLED_APPS = stringSetPreferencesKey("disabled_apps")
        val IGNORE_MULTI = booleanPreferencesKey("ignore_multiple_faces")
        val FPS = intPreferencesKey("analysis_fps")
        val BATTERY_SAVER = booleanPreferencesKey("battery_saver")

        val CAL_HEAD = stringPreferencesKey("calibration_head")
        val CAL_GAZE = stringPreferencesKey("calibration_gaze")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val ACCESSIBILITY_CONSENT = booleanPreferencesKey("accessibility_consent")
        val PREMIUM_CACHE = booleanPreferencesKey("premium_cache")
        val DEBUG_PREMIUM = booleanPreferencesKey("debug_premium")
        val USAGE_DAY = stringPreferencesKey("usage_day")
        val USAGE_MS = longPreferencesKey("usage_ms")
    }

    val settings: Flow<UserSettings> = store.data.map { readSettings(it) }.distinctUntilChanged()

    suspend fun updateSettings(transform: (UserSettings) -> UserSettings) {
        store.edit { p ->
            val s = transform(readSettings(p))
            p[Keys.MODE] = s.mode.name
            p[Keys.SENSITIVITY] = s.sensitivity
            p[Keys.HEAD_DEAD_ZONE] = s.headDeadZoneDeg
            p[Keys.GAZE_DEAD_ZONE] = s.gazeDeadZone
            p[Keys.COOLDOWN] = s.cooldownMs
            p[Keys.MIN_HOLD] = s.minHoldMs
            p[Keys.INVERT] = s.invertVertical
            p[Keys.ENABLED_COMMANDS] = s.enabledCommands.map { it.name }.toSet()
            val mapping = s.customMapping
            if (mapping == null) p.remove(Keys.CUSTOM_MAPPING) else p[Keys.CUSTOM_MAPPING] = Codecs.encodeMapping(mapping)
            p[Keys.DISABLED_APPS] = s.disabledApps
            p[Keys.IGNORE_MULTI] = s.ignoreMultipleFaces
            p[Keys.FPS] = s.analysisFps
            p[Keys.BATTERY_SAVER] = s.batterySaver
        }
    }

    private fun readSettings(p: Preferences): UserSettings {
        val d = UserSettings()
        return UserSettings(
            mode = p[Keys.MODE]?.let { runCatching { TrackingMode.valueOf(it) }.getOrNull() } ?: d.mode,
            sensitivity = p[Keys.SENSITIVITY] ?: d.sensitivity,
            headDeadZoneDeg = p[Keys.HEAD_DEAD_ZONE] ?: d.headDeadZoneDeg,
            gazeDeadZone = p[Keys.GAZE_DEAD_ZONE] ?: d.gazeDeadZone,
            cooldownMs = p[Keys.COOLDOWN] ?: d.cooldownMs,
            minHoldMs = p[Keys.MIN_HOLD] ?: d.minHoldMs,
            invertVertical = p[Keys.INVERT] ?: d.invertVertical,
            enabledCommands = p[Keys.ENABLED_COMMANDS]
                ?.mapNotNull { runCatching { Command.valueOf(it) }.getOrNull() }?.toSet()
                ?: d.enabledCommands,
            customMapping = Codecs.decodeMapping(p[Keys.CUSTOM_MAPPING]),
            disabledApps = p[Keys.DISABLED_APPS] ?: d.disabledApps,
            ignoreMultipleFaces = p[Keys.IGNORE_MULTI] ?: d.ignoreMultipleFaces,
            analysisFps = p[Keys.FPS] ?: d.analysisFps,
            batterySaver = p[Keys.BATTERY_SAVER] ?: d.batterySaver,
        )
    }

    val calibrations: Flow<Calibrations> = store.data.map { p ->
        Calibrations(Codecs.decodeCalibration(p[Keys.CAL_HEAD]), Codecs.decodeCalibration(p[Keys.CAL_GAZE]))
    }.distinctUntilChanged()

    suspend fun saveCalibration(mode: TrackingMode, calibration: Calibration) {
        store.edit { it[if (mode == TrackingMode.HEAD) Keys.CAL_HEAD else Keys.CAL_GAZE] = Codecs.encodeCalibration(calibration) }
    }

    val onboardingDone: Flow<Boolean> = store.data.map { it[Keys.ONBOARDING_DONE] ?: false }.distinctUntilChanged()

    suspend fun setOnboardingDone() = store.edit { it[Keys.ONBOARDING_DONE] = true }

    /** Consentement explicite à la divulgation du service d'accessibilité (exigence Google Play). */
    val accessibilityConsent: Flow<Boolean> = store.data.map { it[Keys.ACCESSIBILITY_CONSENT] ?: false }.distinctUntilChanged()

    suspend fun setAccessibilityConsent(value: Boolean) = store.edit { it[Keys.ACCESSIBILITY_CONSENT] = value }

    /** Dernier statut Premium connu, pour fonctionner hors ligne en attendant Play Billing. */
    val cachedPremium: Flow<Boolean> = store.data.map { it[Keys.PREMIUM_CACHE] ?: false }

    suspend fun setCachedPremium(value: Boolean) = store.edit { it[Keys.PREMIUM_CACHE] = value }

    /** Premium simulé pour tester sans Google Play. Lu uniquement dans les builds debug (voir BillingRepository). */
    val debugPremium: Flow<Boolean> = store.data.map { it[Keys.DEBUG_PREMIUM] ?: false }.distinctUntilChanged()

    suspend fun setDebugPremium(value: Boolean) = store.edit { it[Keys.DEBUG_PREMIUM] = value }

    val usage: Flow<UsageState?> = store.data.map { p ->
        val day = p[Keys.USAGE_DAY]?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@map null
        UsageState(day, p[Keys.USAGE_MS] ?: 0L)
    }

    suspend fun saveUsage(state: UsageState) = store.edit {
        it[Keys.USAGE_DAY] = state.day.toString()
        it[Keys.USAGE_MS] = state.usedMs
    }
}
