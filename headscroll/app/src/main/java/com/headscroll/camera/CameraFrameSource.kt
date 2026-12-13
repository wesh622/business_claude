package com.headscroll.camera

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Caméra frontale basse résolution (≈ 480×360) avec limitation du nombre d'images analysées (§4.1, §9).
 * Les images ne sont jamais enregistrées : chaque image est analysée puis libérée.
 */
class CameraFrameSource(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
) {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var boundUseCases: List<UseCase> = emptyList()

    @Volatile private var minIntervalMs = 66L
    @Volatile private var lastFrameMs = 0L
    @Volatile private var active = false

    /**
     * Démarre l'analyse. [onFrame] est appelé sur un thread d'analyse dédié ; l'image est fermée
     * automatiquement après l'appel.
     */
    fun start(
        rgba: Boolean,
        fps: Int,
        preview: Preview? = null,
        onError: (Throwable) -> Unit = {},
        onFrame: (ImageProxy, Long) -> Unit,
    ) {
        minIntervalMs = 1000L / fps.coerceIn(1, 30)
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val cameraProvider = future.get()
                provider = cameraProvider
                unbind()

                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(
                                ResolutionStrategy(Size(480, 360), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                            )
                            .build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(
                        if (rgba) ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888 else ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888,
                    )
                    .build()
                analysis.setAnalyzer(executor) { image -> analyze(image, onFrame) }

                val useCases = listOfNotNull(preview, analysis)
                active = true
                cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, *useCases.toTypedArray())
                boundUseCases = useCases
            } catch (e: Exception) {
                Log.e(TAG, "Impossible de démarrer la caméra", e)
                active = false
                onError(e)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun analyze(image: ImageProxy, onFrame: (ImageProxy, Long) -> Unit) {
        image.use {
            if (!active) return
            val now = SystemClock.elapsedRealtime()
            if (now - lastFrameMs < minIntervalMs) return // limite d'images/s : économie de batterie
            lastFrameMs = now
            try {
                onFrame(image, now)
            } catch (e: Exception) {
                Log.e(TAG, "Erreur d'analyse", e)
            }
        }
    }

    /** Coupe la caméra (doit être appelé sur le thread principal). */
    fun stop() {
        active = false
        unbind()
    }

    fun shutdown() {
        stop()
        executor.shutdown()
    }

    /** Exécute [block] sur le thread d'analyse (pour libérer les modèles sans course). */
    fun runOnAnalysisThread(block: () -> Unit) {
        if (!executor.isShutdown) executor.execute(block)
    }

    private fun unbind() {
        val p = provider ?: return
        if (boundUseCases.isNotEmpty()) {
            (boundUseCases.firstOrNull { it is ImageAnalysis } as? ImageAnalysis)?.clearAnalyzer()
            p.unbind(*boundUseCases.toTypedArray())
            boundUseCases = emptyList()
        }
    }

    private companion object {
        const val TAG = "CameraFrameSource"
    }
}
