package com.traductor.camara.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import android.util.Size
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.math.max

/** Zoom actual y el rango que permite la cámara de este teléfono (por ejemplo 0.6x – 10x). */
data class ZoomInfo(val ratio: Float = 1f, val min: Float = 1f, val max: Float = 1f)

/** Acceso a la cámara desde la pantalla (enfocar, zoom, tomar la foto). */
class CameraHandle {
    internal var previewView: PreviewView? = null
    internal var controller: LifecycleCameraController? = null

    private val _zoom = MutableStateFlow(ZoomInfo())
    val zoom: StateFlow<ZoomInfo> = _zoom.asStateFlow()

    internal fun onZoomState(state: ZoomState) {
        _zoom.value = ZoomInfo(state.zoomRatio, state.minZoomRatio, state.maxZoomRatio)
    }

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

    /** Cambia el zoom, dentro del rango que permite la cámara. */
    fun setZoom(ratio: Float) {
        val info = _zoom.value
        controller?.setZoomRatio(ratio.coerceIn(info.min, info.max))
    }

    /**
     * Toma una foto en máxima calidad y la entrega derecha como imagen en memoria.
     * No se escribe ningún archivo. Entrega null si la cámara falla.
     *
     * @param surfaceRotation cómo está sostenido el teléfono (medido por la app, con histéresis);
     *   define si la foto sale vertical u horizontal.
     */
    fun takePhoto(executor: Executor, surfaceRotation: Int?, onResult: (Bitmap?) -> Unit) {
        val camera = controller
        if (camera == null) {
            onResult(null)
            return
        }
        val wanted = surfaceRotation?.let { rotation ->
            runCatching { camera.cameraInfo?.getSensorRotationDegrees(rotation) }.getOrNull()
        }
        camera.takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val bitmap = try {
                    uprightBitmap(image, wanted)
                } catch (e: Exception) {
                    Log.w("Traductor", "No se pudo convertir la foto", e)
                    null
                } finally {
                    image.close()
                }
                onResult(bitmap)
            }

            override fun onError(exception: ImageCaptureException) {
                Log.w("Traductor", "Fallo al tomar la foto", exception)
                onResult(null)
            }
        })
    }

    private fun uprightBitmap(image: ImageProxy, wantedRotation: Int?): Bitmap {
        val source = image.toBitmap()
        // Si la imagen llega con la forma del sensor (más ancha que alta), aún no está girada
        // y se puede aplicar la rotación medida por la app; si no, se usa la de la cámara.
        val sensorShaped = source.width >= source.height
        val rotation = if (wantedRotation != null && sensorShaped) wantedRotation else image.imageInfo.rotationDegrees
        val longSide = max(source.width, source.height)
        val scale = if (longSide > MAX_PHOTO_SIDE) MAX_PHOTO_SIDE.toFloat() / longSide else 1f
        if (rotation == 0 && scale == 1f) return source
        val matrix = Matrix().apply {
            postRotate(rotation.toFloat())
            postScale(scale, scale)
        }
        val result = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (result !== source) source.recycle()
        return result
    }

    private companion object {
        /** Lado máximo de la foto: suficiente para leer letra pequeña sin agotar la memoria. */
        const val MAX_PHOTO_SIDE = 4096
    }
}

/**
 * Vista previa de la cámara trasera.
 * - Modo en vivo: analiza cada fotograma (nada se guarda) y llena la pantalla.
 * - Modo foto: prepara la captura en máxima calidad y muestra la imagen completa,
 *   exactamente lo que saldrá en la foto. La foto solo vive en memoria.
 */
@Composable
fun CameraPreview(
    handle: CameraHandle,
    analyzer: ImageAnalysis.Analyzer,
    executor: Executor,
    photoMode: Boolean,
    analyzing: Boolean,
    torchOn: Boolean,
    analysisSize: Size,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(if (photoMode) CameraController.IMAGE_CAPTURE else CameraController.IMAGE_ANALYSIS)
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
            imageAnalysisResolutionSelector = resolutionFor(analysisSize)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            // Vista previa y foto con la misma forma (4:3), así el marco muestra justo lo que saldrá
            previewResolutionSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .build()
            imageCaptureResolutionSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                .build()
            isTapToFocusEnabled = false // lo hace la pantalla, con su propio anillo de enfoque
            isPinchToZoomEnabled = false // lo hace la pantalla, junto con los botones de zoom
        }
    }

    DisposableEffect(lifecycleOwner) {
        controller.bindToLifecycle(lifecycleOwner)
        handle.controller = controller
        val zoomObserver = Observer<ZoomState> { handle.onZoomState(it) }
        controller.zoomState.observe(lifecycleOwner, zoomObserver)
        onDispose {
            controller.zoomState.removeObserver(zoomObserver)
            controller.unbind()
            handle.controller = null
            handle.previewView = null
        }
    }

    LaunchedEffect(photoMode) {
        controller.setEnabledUseCases(
            if (photoMode) CameraController.IMAGE_CAPTURE else CameraController.IMAGE_ANALYSIS
        )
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

    // Una vista nueva al cambiar de modo: así la imagen se ajusta seguro (llenar o completa)
    key(photoMode) {
        AndroidView(
            factory = { viewContext ->
                PreviewView(viewContext).apply {
                    if (photoMode) implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = scaleTypeFor(photoMode)
                    this.controller = controller
                    handle.previewView = this
                }
            },
            onRelease = { view -> view.controller = null },
            modifier = modifier,
        )
    }
}

/** En vivo la imagen llena la pantalla; en Foto se ve completa, tal como saldrá. */
private fun scaleTypeFor(photoMode: Boolean): PreviewView.ScaleType =
    if (photoMode) PreviewView.ScaleType.FIT_CENTER else PreviewView.ScaleType.FILL_CENTER

private fun resolutionFor(size: Size): ResolutionSelector = ResolutionSelector.Builder()
    .setResolutionStrategy(
        ResolutionStrategy(size, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
    )
    .build()
