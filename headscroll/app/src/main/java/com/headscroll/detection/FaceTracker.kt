package com.headscroll.detection

import androidx.camera.core.ImageProxy
import com.headscroll.core.GazeRatio
import com.headscroll.core.HeadPose
import java.io.Closeable

/** Mesure brute pour une image. Aucune image n'est conservée. */
data class TrackerResult(
    val timestampMs: Long,
    val faceCount: Int,
    /** Angles de la tête (ML Kit : angles d'Euler ; MediaPipe : matrice de transformation). */
    val head: HeadPose?,
    /** Position de l'iris (mode regard uniquement). */
    val gaze: GazeRatio?,
)

/** Moteur de détection appelé sur le thread d'analyse. N'appelle pas [ImageProxy.close]. */
interface FaceTracker : Closeable {
    fun analyze(image: ImageProxy, timestampMs: Long): TrackerResult
}
