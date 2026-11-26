package com.traductor.camara.camera

import android.util.Size
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/** Acceso a la cámara desde la pantalla (por ejemplo, para enfocar donde se toca). */
class CameraHandle {
    internal var previewView: PreviewView? = null
    internal var controller: LifecycleCameraController? = null

    /** Enfoca y ajusta la exposición en el punto tocado (coordenadas de la vista). */
    fun focusAt(x: Float, y: Float) {
        val view = previewView ?: return
        val camera = controller?.cameraControl ?: return
        val point = view.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
        )
            .setAutoCancelDuration(5, TimeUnit.SECONDS)
            .build()
        camera.startFocusAndMetering(action)
    }
}

/**
 * Vista previa de la cámara trasera con análisis de texto.
 * Solo se activan la vista previa y el análisis: la app no tiene función de tomar fotos.
 * Pellizcar para hacer zoom funciona automáticamente; el enfoque al tocar lo maneja [CameraHandle].
 */
@Composable
fun CameraPreview(
    handle: CameraHandle,
    analyzer: ImageAnalysis.Analyzer,
    executor: Executor,
    analyzing: Boolean,
    torchOn: Boolean,
    analysisSize: Size,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
            imageAnalysisResolutionSelector = resolutionFor(analysisSize)
            isTapToFocusEnabled = false // lo hace la pantalla, con su propio anillo de enfoque
        }
    }

    DisposableEffect(lifecycleOwner) {
        controller.bindToLifecycle(lifecycleOwner)
        handle.controller = controller
        onDispose {
            controller.unbind()
            handle.controller = null
            handle.previewView = null
        }
    }

    LaunchedEffect(analysisSize) {
        controller.imageAnalysisResolutionSelector = resolutionFor(analysisSize)
    }

    LaunchedEffect(analyzing, analyzer) {
        if (analyzing) {
            controller.setImageAnalysisAnalyzer(executor, analyzer)
        } else {
            controller.clearImageAnalysisAnalyzer()
        }
    }

    LaunchedEffect(torchOn) {
        controller.enableTorch(torchOn)
    }

    AndroidView(
        factory = { viewContext ->
            PreviewView(viewContext).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                this.controller = controller
                handle.previewView = this
            }
        },
        modifier = modifier,
    )
}

private fun resolutionFor(size: Size): ResolutionSelector = ResolutionSelector.Builder()
    .setResolutionStrategy(
        ResolutionStrategy(size, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
    )
    .build()
