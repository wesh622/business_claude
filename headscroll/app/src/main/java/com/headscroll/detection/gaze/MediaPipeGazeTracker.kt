package com.headscroll.detection.gaze

import android.content.Context
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.headscroll.core.EyeLandmarks
import com.headscroll.core.GazeMath
import com.headscroll.core.GazeRatio
import com.headscroll.core.Point2
import com.headscroll.detection.FaceTracker
import com.headscroll.detection.TrackerResult

/**
 * Suivi du regard avec MediaPipe Face Landmarker (478 points, iris inclus), 100 % local (§4.2).
 * Calcule la position de l'iris par rapport aux coins de l'œil, moyennée sur les deux yeux, et la
 * pose de la tête (matrice de transformation) pour compenser les petits mouvements.
 *
 * Nécessite un flux caméra RGBA_8888.
 */
class MediaPipeGazeTracker(context: Context) : FaceTracker {
    private val landmarker: FaceLandmarker = FaceLandmarker.createFromOptions(
        context,
        FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).setDelegate(Delegate.CPU).build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumFaces(2) // pour l'option « désactiver si plusieurs visages »
            .setMinFaceDetectionConfidence(0.5f)
            .setMinFacePresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .setOutputFaceBlendshapes(false)
            .setOutputFacialTransformationMatrixes(true)
            .build(),
    )
    private var lastTimestamp = -1L

    override fun analyze(image: ImageProxy, timestampMs: Long): TrackerResult {
        val rotation = image.imageInfo.rotationDegrees
        val bitmap = image.toBitmap()
        val mpImage = BitmapImageBuilder(bitmap).build()
        // detectForVideo exige des horodatages strictement croissants.
        val ts = if (timestampMs <= lastTimestamp) lastTimestamp + 1 else timestampMs
        lastTimestamp = ts
        val result = landmarker.detectForVideo(
            mpImage,
            ImageProcessingOptions.builder().setRotationDegrees(rotation).build(),
            ts,
        )
        mpImage.close()

        val faces = result.faceLandmarks()
        if (faces.isEmpty()) return TrackerResult(timestampMs, 0, null, null)

        // Dimensions de l'image redressée : les coordonnées normalisées sont converties en pixels
        // pour que les projections (produits scalaires) ne soient pas déformées.
        val (w, h) = if (rotation % 180 == 0) bitmap.width to bitmap.height else bitmap.height to bitmap.width
        val index = faces.indices.maxBy { faceArea(faces[it]) }
        val lm = faces[index]
        val gaze = if (lm.size >= IRIS_LANDMARK_COUNT) {
            fun p(i: Int) = Point2(lm[i].x() * w, lm[i].y() * h)
            val eye1 = EyeLandmarks(cornerA = p(33), cornerB = p(133), upperLid = p(159), lowerLid = p(145), iris = p(468))
            val eye2 = EyeLandmarks(cornerA = p(362), cornerB = p(263), upperLid = p(386), lowerLid = p(374), iris = p(473))
            GazeMath.combine(GazeMath.eyeRatio(eye1), GazeMath.eyeRatio(eye2))
        } else {
            GazeRatio(0.5f, 0.5f, confident = false)
        }
        val pose = result.facialTransformationMatrixes().orElse(null)?.getOrNull(index)?.let(GazeMath::headPoseFromMatrix)
        return TrackerResult(timestampMs, faces.size, pose, gaze)
    }

    private fun faceArea(points: List<NormalizedLandmark>): Float {
        val xs = points.map { it.x() }
        val ys = points.map { it.y() }
        return (xs.max() - xs.min()) * (ys.max() - ys.min())
    }

    override fun close() = landmarker.close()

    companion object {
        /** Téléchargé par la tâche Gradle `downloadFaceModel`. */
        const val MODEL = "face_landmarker.task"
        private const val IRIS_LANDMARK_COUNT = 478
    }
}
