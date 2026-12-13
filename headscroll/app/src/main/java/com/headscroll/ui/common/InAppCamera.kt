package com.headscroll.ui.common

import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.headscroll.camera.CameraFrameSource
import com.headscroll.camera.InAppCamera
import kotlinx.coroutines.flow.update

/**
 * Caméra frontale utilisée dans l'app (calibration, mode test), liée au cycle de vie de l'écran.
 * Pendant ce temps, le service d'arrière-plan libère la caméra.
 *
 * @param showPreview affiche l'aperçu (mode test) ; l'aperçu n'est jamais enregistré.
 */
@Composable
fun FrontCameraAnalysis(
    rgba: Boolean,
    fps: Int,
    showPreview: Boolean,
    onFrame: (ImageProxy, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnFrame = rememberUpdatedState(onFrame)
    val previewView = remember { if (showPreview) PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } else null }

    DisposableEffect(lifecycleOwner, rgba, fps) {
        InAppCamera.inUse.update { it + 1 }
        val source = CameraFrameSource(context, lifecycleOwner)
        val preview = previewView?.let { view -> Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) } }
        source.start(rgba = rgba, fps = fps, preview = preview) { image, ts -> currentOnFrame.value(image, ts) }
        onDispose {
            source.shutdown()
            InAppCamera.inUse.update { it - 1 }
        }
    }

    if (previewView != null) {
        Box(modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(16.dp))) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f))
        }
    }
}
