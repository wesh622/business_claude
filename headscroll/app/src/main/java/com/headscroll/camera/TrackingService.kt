package com.headscroll.camera

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.headscroll.accessibility.AccessibilityBridge
import com.headscroll.accessibility.HeadScrollAccessibilityService
import com.headscroll.appContainer
import com.headscroll.core.Calibration
import com.headscroll.core.DailyUsageLimiter
import com.headscroll.core.DetectorEvent
import com.headscroll.core.FeatureFlags
import com.headscroll.core.TrackingMode
import com.headscroll.core.UsageState
import com.headscroll.core.UserSettings
import com.headscroll.data.Calibrations
import com.headscroll.detection.PipelineConfig
import com.headscroll.detection.TrackingPipeline
import com.headscroll.detection.gaze.MediaPipeGazeTracker
import com.headscroll.detection.head.MlKitHeadTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** État public du service, affiché sur l'écran d'accueil. */
data class TrackingServiceState(
    val running: Boolean = false,
    val paused: Boolean = false,
    val cameraActive: Boolean = false,
    val foregroundApp: String? = null,
    val activeMode: TrackingMode = TrackingMode.HEAD,
    val gazeFallback: Boolean = false,
    val limitReached: Boolean = false,
    val lastCommand: DetectorEvent? = null,
)

/** Signale qu'un écran de l'app (calibration, mode test) utilise la caméra : le service la libère. */
object InAppCamera {
    val inUse = MutableStateFlow(0)
}

/**
 * Service au premier plan de type « camera » (§4.4).
 * - Démarré depuis l'interface (obligatoire pour la caméra en arrière-plan depuis Android 14).
 * - Caméra allumée uniquement quand une app compatible est au premier plan et l'écran allumé.
 * - Notification permanente avec « Pause » et « Arrêter ».
 */
class TrackingService : LifecycleService() {

    private lateinit var camera: CameraFrameSource
    private lateinit var pipeline: TrackingPipeline
    private val paused = MutableStateFlow(false)
    private val screenOn = MutableStateFlow(true)
    private var startedForeground = false
    private var observing = false
    @Volatile private var currentDesired: Desired? = null
    private var usageJob: Job? = null

    private data class Desired(
        val cameraOn: Boolean,
        val mode: TrackingMode,
        val fps: Int,
        val pipelineConfig: PipelineConfig,
        val foregroundLabel: String?,
        val limitReached: Boolean,
        val paused: Boolean,
    )

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> screenOn.value = false
                Intent.ACTION_SCREEN_ON -> screenOn.value = true
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        camera = CameraFrameSource(this, this)
        pipeline = TrackingPipeline(
            headTrackerFactory = { MlKitHeadTracker() },
            gazeTrackerFactory = { MediaPipeGazeTracker(applicationContext) },
        )
        screenOn.value = getSystemService(PowerManager::class.java).isInteractive
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        TrackingNotification.createChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                stopTracking()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> paused.value = true
            ACTION_RESUME -> paused.value = false
        }

        if (!startedForeground) {
            if (!goForeground()) return START_NOT_STICKY
        }
        if (!observing) {
            observing = true
            observe()
        }
        // Pas de redémarrage automatique : Android 14+ interdit de rouvrir la caméra depuis l'arrière-plan.
        return START_NOT_STICKY
    }

    private fun goForeground(): Boolean {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Permission caméra manquante")
            stopSelf()
            return false
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0
        return try {
            ServiceCompat.startForeground(this, TrackingNotification.ID, TrackingNotification.build(this, state.value), type)
            startedForeground = true
            _state.update { it.copy(running = true) }
            true
        } catch (e: Exception) {
            // Ex. ForegroundServiceStartNotAllowedException si démarré depuis l'arrière-plan.
            Log.e(TAG, "Impossible de passer au premier plan", e)
            stopSelf()
            false
        }
    }

    private fun observe() {
        val container = appContainer
        val catalog = container.appCatalog
        val limiter = DailyUsageLimiter(if (FeatureFlags.FREE_DAILY_LIMIT_ENABLED) FeatureFlags.FREE_DAILY_LIMIT_MINUTES else null)

        val environment = combine(
            AccessibilityBridge.foregroundPackage,
            paused,
            screenOn,
            InAppCamera.inUse,
        ) { pkg, isPaused, isScreenOn, inAppUsers -> Environment(pkg, isPaused, isScreenOn, inAppUsers > 0) }

        val preferences = combine(
            container.settings.settings,
            container.settings.calibrations,
            container.billing.status,
            container.settings.usage,
        ) { settings, calibrations, premium, usage -> Preferences(settings, calibrations, premium.isPremium, usage) }

        lifecycleScope.launch {
            combine(environment, preferences) { env, pref ->
                val isPremium = pref.isPremium
                val mode = pref.settings.effectiveMode(isPremium)
                val limitReached = limiter.isExhausted(pref.usage, System.currentTimeMillis(), isPremium)
                val compatible = catalog.isCompatible(env.foregroundPackage, pref.settings.disabledApps)
                val config = PipelineConfig(
                    mode = mode,
                    headCalibration = pref.calibrations.head ?: Calibration.DEFAULT_HEAD,
                    gazeCalibration = pref.calibrations.gaze ?: Calibration.DEFAULT_GAZE,
                    headConfig = pref.settings.detectorConfig(TrackingMode.HEAD, isPremium),
                    gazeConfig = pref.settings.detectorConfig(TrackingMode.GAZE, isPremium),
                )
                Desired(
                    cameraOn = compatible && !env.paused && env.screenOn && !env.inAppCameraInUse && !limitReached,
                    mode = mode,
                    fps = pref.settings.effectiveFps,
                    pipelineConfig = config,
                    foregroundLabel = catalog.labelOf(env.foregroundPackage),
                    limitReached = limitReached,
                    paused = env.paused,
                )
            }.distinctUntilChanged().collect { applyDesired(it) }
        }
    }

    private data class Environment(
        val foregroundPackage: String?,
        val paused: Boolean,
        val screenOn: Boolean,
        val inAppCameraInUse: Boolean,
    )

    private data class Preferences(
        val settings: UserSettings,
        val calibrations: Calibrations,
        val isPremium: Boolean,
        val usage: UsageState?,
    )

    private fun applyDesired(desired: Desired) {
        val previous = currentDesired
        currentDesired = desired
        val now = SystemClock.elapsedRealtime()
        dispatch(pipeline.configure(desired.pipelineConfig, now))

        val cameraSettingsChanged = previous == null || previous.mode != desired.mode || previous.fps != desired.fps
        val wasOn = previous?.cameraOn == true
        when {
            desired.cameraOn && (!wasOn || cameraSettingsChanged) -> startCamera(desired)
            !desired.cameraOn && wasOn -> stopCamera()
        }

        _state.update {
            it.copy(
                running = true,
                paused = desired.paused,
                cameraActive = desired.cameraOn,
                foregroundApp = desired.foregroundLabel,
                activeMode = desired.mode,
                limitReached = desired.limitReached,
            )
        }
        TrackingNotification.update(this, _state.value)
    }

    private fun startCamera(desired: Desired) {
        camera.start(
            rgba = pipeline.needsRgba(desired.mode),
            fps = desired.fps,
            onError = { stopCamera() },
        ) { image, timestamp ->
            val output = pipeline.process(image, timestamp) ?: return@start
            dispatch(output.events)
            if (output.gazeFallback != _state.value.gazeFallback) {
                _state.update { it.copy(gazeFallback = output.gazeFallback) }
            }
        }
        startUsageTracking()
    }

    private fun stopCamera() {
        camera.stop()
        dispatch(pipeline.reset(SystemClock.elapsedRealtime()))
        usageJob?.cancel()
        usageJob = null
    }

    /** Envoie les gestes, uniquement si une app compatible est toujours au premier plan. */
    private fun dispatch(events: List<DetectorEvent>) {
        if (events.isEmpty()) return
        val service = HeadScrollAccessibilityService.instance
        val compatibleNow = currentDesired?.cameraOn == true
        for (event in events) {
            if (event is DetectorEvent.HoldReleased || compatibleNow) {
                service?.perform(event)
                if (event is DetectorEvent.Triggered) _state.update { it.copy(lastCommand = event) }
            }
        }
    }

    private fun startUsageTracking() {
        if (!FeatureFlags.FREE_DAILY_LIMIT_ENABLED) return
        usageJob?.cancel()
        usageJob = lifecycleScope.launch {
            val settings = appContainer.settings
            val limiter = DailyUsageLimiter(FeatureFlags.FREE_DAILY_LIMIT_MINUTES)
            while (isActive) {
                delay(USAGE_TICK_MS)
                val updated = limiter.record(settings.usage.first(), System.currentTimeMillis(), USAGE_TICK_MS)
                settings.saveUsage(updated)
            }
        }
    }

    private fun stopTracking() {
        if (::camera.isInitialized) stopCamera()
        _state.value = TrackingServiceState()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        unregisterReceiver(screenReceiver)
        camera.stop()
        dispatch(pipeline.reset(SystemClock.elapsedRealtime()))
        camera.runOnAnalysisThread { pipeline.release() } // libère les modèles après la dernière image
        camera.shutdown()
        _state.value = TrackingServiceState()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TrackingService"
        private const val USAGE_TICK_MS = 10_000L
        const val ACTION_START = "com.headscroll.action.START"
        const val ACTION_PAUSE = "com.headscroll.action.PAUSE"
        const val ACTION_RESUME = "com.headscroll.action.RESUME"
        const val ACTION_STOP = "com.headscroll.action.STOP"

        private val _state = MutableStateFlow(TrackingServiceState())
        val state: StateFlow<TrackingServiceState> = _state.asStateFlow()

        /** À appeler depuis l'interface (app visible), jamais depuis l'arrière-plan. */
        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, TrackingService::class.java).setAction(ACTION_START))
        }

        fun stop(context: Context) {
            if (!state.value.running) return
            context.startService(Intent(context, TrackingService::class.java).setAction(ACTION_STOP))
        }

        fun setPaused(context: Context, paused: Boolean) {
            if (!state.value.running) return
            context.startService(Intent(context, TrackingService::class.java).setAction(if (paused) ACTION_PAUSE else ACTION_RESUME))
        }
    }
}
