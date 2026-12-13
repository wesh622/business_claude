package com.headscroll.detection.head

import android.graphics.ImageFormat
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.headscroll.core.HeadPose
import com.headscroll.detection.FaceTracker
import com.headscroll.detection.TrackerResult

/**
 * Détection de la tête avec ML Kit Face Detection (modèle embarqué, 100 % local), mode rapide (§4.1).
 * headEulerAngleX = haut/bas, headEulerAngleY = gauche/droite.
 */
class MlKitHeadTracker : FaceTracker {
    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setMinFaceSize(0.2f)
            .build(),
    )

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(image: ImageProxy, timestampMs: Long): TrackerResult {
        val rotation = image.imageInfo.rotationDegrees
        val mediaImage = image.image
        val input = if (image.format == ImageFormat.YUV_420_888 && mediaImage != null) {
            InputImage.fromMediaImage(mediaImage, rotation)
        } else {
            InputImage.fromBitmap(image.toBitmap(), rotation) // flux RGBA (mode regard en repli)
        }
        val faces = try {
            Tasks.await(detector.process(input))
        } catch (e: Exception) {
            Log.w(TAG, "Échec de détection", e)
            return TrackerResult(timestampMs, 0, null, null)
        }
        // Le plus grand visage = l'utilisateur, le plus proche de l'écran.
        val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
        return TrackerResult(
            timestampMs = timestampMs,
            faceCount = faces.size,
            head = face?.let { HeadPose(pitch = it.headEulerAngleX, yaw = it.headEulerAngleY, roll = it.headEulerAngleZ) },
            gaze = null,
        )
    }

    override fun close() = detector.close()

    private companion object {
        const val TAG = "MlKitHeadTracker"
    }
}
