package com.traductor.camara.ui

import android.content.res.Configuration
import android.util.Size
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.view.Surface
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.traductor.camara.camera.CameraHandle
import com.traductor.camara.camera.CameraPreview
import com.traductor.camara.model.CaptureMode
import com.traductor.camara.model.PhotoState
import com.traductor.camara.settings.OrientationMode
import com.traductor.camara.ui.theme.GlassBorder
import com.traductor.camara.ui.theme.GlassColor
import com.traductor.camara.viewmodel.CameraViewModel

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    onOpenSettings: () -> Unit,
    onOpenAppearance: () -> Unit,
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val photo by viewModel.photo.collectAsStateWithLifecycle()

    // Foto tomada: mostrar el resultado en lugar de la cámara
    if (photo !is PhotoState.None) {
        PhotoResultScreen(
            state = photo,
            settings = settings,
            onClose = viewModel::closePhoto,
            onCorrect = viewModel::correctPhrase,
        )
        return
    }

    val context = LocalContext.current
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val clipboard = LocalClipboardManager.current

    var picker by remember { mutableStateOf<LanguageSide?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    val cameraHandle = remember { CameraHandle() }
    var focusTap by remember { mutableStateOf<FocusTap?>(null) }
    var capturing by remember { mutableStateOf(false) }
    var shotKey by remember { mutableIntStateOf(0) }
    val photoMode = ui.mode == CaptureMode.PHOTO
    val zoom by cameraHandle.zoom.collectAsStateWithLifecycle()
    val deviceDegrees by viewModel.deviceOrientation.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val zoomAnimation = remember { Animatable(1f) }

    LaunchedEffect(zoom.ratio) { viewModel.setZoomRatio(zoom.ratio) }

    /** Cambia el zoom con una transición suave, como la cámara del teléfono. */
    fun animateZoom(target: Float) {
        scope.launch {
            zoomAnimation.snapTo(zoom.ratio)
            zoomAnimation.animateTo(target, tween(280)) { cameraHandle.setZoom(value) }
        }
    }

    LifecycleStartEffect(viewModel) {
        viewModel.onCameraVisible()
        onStopOrDispose { viewModel.onCameraHidden() }
    }

    // Orientación de la pantalla: el giroscopio necesita saber qué eje es horizontal
    val rotation = remember(configuration) { view.display?.rotation ?: Surface.ROTATION_0 }
    LaunchedEffect(rotation) { viewModel.setDisplayRotation(rotation) }

    DisposableEffect(settings.keepScreenOn) {
        view.keepScreenOn = settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    fun copyTranslations() {
        val text = viewModel.visibleTranslations()
        if (text.isBlank()) {
            Toast.makeText(context, "No hay traducciones en pantalla", Toast.LENGTH_SHORT).show()
        } else {
            clipboard.setText(AnnotatedString(text))
            Toast.makeText(context, "Traducción copiada", Toast.LENGTH_SHORT).show()
        }
    }

    fun takePhoto() {
        if (capturing) return
        if (!ui.ready) {
            Toast.makeText(context, ui.status ?: "Preparando el idioma…", Toast.LENGTH_SHORT).show()
            return
        }
        capturing = true
        shotKey++
        cameraHandle.takePhoto(viewModel.analysisExecutor, viewModel.photoSurfaceRotation) { bitmap ->
            view.post {
                capturing = false
                viewModel.processPhoto(bitmap)
            }
        }
    }

    fun cycleOrientation() {
        val mode = viewModel.cycleOrientation()
        Toast.makeText(context, "Orientación: ${mode.label}", Toast.LENGTH_SHORT).show()
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        CameraPreview(
            handle = cameraHandle,
            analyzer = viewModel.analyzer,
            executor = viewModel.analysisExecutor,
            photoMode = photoMode,
            analyzing = !photoMode && ui.ready && !ui.paused,
            torchOn = ui.torchOn,
            analysisSize = Size(settings.quality.width, settings.quality.height),
            modifier = Modifier.fillMaxSize(),
        )

        if (!photoMode) {
            TranslationOverlay(
                tracks = tracks,
                currentMotion = viewModel::currentMotion,
                settings = settings,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (photoMode) {
            PhotoFrameGuide(
                landscapeScreen = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
                shotKey = shotKey,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Tocar para enfocar y pellizcar para hacer zoom (los botones de encima siguen funcionando)
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { position ->
                        cameraHandle.focusAt(position.x, position.y)
                        focusTap = FocusTap(position, System.nanoTime())
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        if (zoomChange != 1f) cameraHandle.setZoom(cameraHandle.zoom.value.ratio * zoomChange)
                    }
                },
        )
        FocusRing(tap = focusTap, modifier = Modifier.fillMaxSize())

        // Degradados suaves para que los controles se lean sobre cualquier imagen
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(170.dp)
                .background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent))),
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(240.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xA6000000)))),
        )

        // Barra superior: idiomas + menú ⋮
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.size(48.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    LanguageBar(
                        source = ui.source,
                        target = ui.target,
                        canSwap = ui.target.canBeSource,
                        onSourceClick = { picker = LanguageSide.SOURCE },
                        onTargetClick = { picker = LanguageSide.TARGET },
                        onSwap = viewModel::swap,
                    )
                }
                Box {
                    GlassButton(Icons.Rounded.MoreVert, "Más opciones", size = 48) { menuOpen = true }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        MenuItem("Ajustes", Icons.Rounded.Settings) { menuOpen = false; onOpenSettings() }
                        MenuItem("Personalización", Icons.Rounded.Palette) { menuOpen = false; onOpenAppearance() }
                        MenuItem("Copiar traducciones", Icons.Rounded.ContentCopy) { menuOpen = false; copyTranslations() }
                        MenuItem("Acerca de", Icons.Rounded.Info) { menuOpen = false; showAbout = true }
                    }
                }
            }

            val message = when {
                ui.status != null -> ui.status
                photoMode && capturing -> "Tomando la foto…"
                photoMode -> "Encuadra el texto y toma la foto"
                ui.paused -> "En pausa"
                tracks.none { !it.translation.isNullOrEmpty() } ->
                    "Apunta a un texto en ${ui.source.name.lowercase()}"
                else -> null
            }
            if (message != null) StatusChip(message)
            if (photoMode) OrientationIndicator(deviceDegrees = deviceDegrees, displayRotation = rotation)
        }

        // Controles inferiores: modo (En vivo / Foto) y linterna · botón principal · orientación
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ZoomBar(zoom = zoom, onSelect = ::animateZoom)
            ModeSwitch(mode = ui.mode, onSelect = viewModel::setMode)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassButton(
                    icon = if (ui.torchOn) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                    description = if (ui.torchOn) "Apagar linterna" else "Encender linterna",
                    active = ui.torchOn,
                    onClick = viewModel::toggleTorch,
                )
                if (photoMode) {
                    ShutterButton(busy = capturing, onClick = ::takePhoto)
                } else {
                    MainButton(paused = ui.paused, onClick = viewModel::togglePause)
                }
                GlassButton(
                    icon = when (settings.orientation) {
                        OrientationMode.AUTO -> Icons.Rounded.ScreenRotation
                        OrientationMode.PORTRAIT -> Icons.Rounded.StayCurrentPortrait
                        OrientationMode.LANDSCAPE -> Icons.Rounded.StayCurrentLandscape
                    },
                    description = "Orientación: ${settings.orientation.label}. Toca para cambiar",
                    active = settings.orientation != OrientationMode.AUTO,
                    onClick = ::cycleOrientation,
                )
            }
        }
    }

    picker?.let { side ->
        LanguagePicker(
            side = side,
            source = ui.source,
            target = ui.target,
            onSelectSource = viewModel::selectSource,
            onSelectTarget = viewModel::selectTarget,
            onDismiss = { picker = null },
        )
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Entendido") } },
            icon = { Icon(Icons.Rounded.Info, contentDescription = null) },
            title = { Text("Traductor en vivo") },
            text = {
                Text(
                    "En vivo: traduce al instante el texto que ves con la cámara.\n" +
                        "Foto: toma una foto y la lee con máxima precisión; puedes tocar cada texto para corregirlo.\n\n" +
                        "Las imágenes nunca se guardan: se procesan en memoria y se descartan. " +
                        "El reconocimiento de texto y la traducción se hacen en tu teléfono.",
                )
            },
        )
    }
}

@Composable
private fun MenuItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick,
    )
}

@Composable
internal fun StatusChip(message: String) {
    Text(
        text = message,
        color = Color.White,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(GlassColor)
            .border(1.dp, GlassBorder, RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Botón redondo translúcido; se ilumina con el color de acento cuando está activo. */
@Composable
internal fun GlassButton(
    icon: ImageVector,
    description: String,
    active: Boolean = false,
    size: Int = 54,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(if (active) primary else GlassColor)
            .border(1.dp, if (active) primary else GlassBorder, CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        Icon(icon, contentDescription = null, tint = if (active) MaterialTheme.colorScheme.onPrimary else Color.White)
    }
}

/** Selector de los dos modos principales: traducir en vivo o tomar una foto. */
@Composable
private fun ModeSwitch(mode: CaptureMode, onSelect: (CaptureMode) -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(GlassColor)
            .border(1.dp, GlassBorder, RoundedCornerShape(50))
            .padding(4.dp),
    ) {
        CaptureMode.entries.forEach { option ->
            val selected = option == mode
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) Color.White else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 18.dp, vertical = 9.dp)
                    .semantics { contentDescription = "Modo ${option.label}" },
            ) {
                Icon(
                    imageVector = if (option == CaptureMode.LIVE) Icons.Rounded.Videocam else Icons.Rounded.PhotoCamera,
                    contentDescription = null,
                    tint = if (selected) Color.Black else Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    option.label,
                    color = if (selected) Color.Black else Color.White,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

/** Obturador del modo Foto. */
@Composable
private fun ShutterButton(busy: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(78.dp)
            .border(3.dp, Color.White.copy(alpha = 0.9f), CircleShape)
            .padding(7.dp)
            .clip(CircleShape)
            .background(Color.White)
            .clickable(enabled = !busy, onClick = onClick)
            .semantics { contentDescription = "Tomar foto y traducir" },
    ) {
        if (busy) {
            CircularProgressIndicator(color = Color.Black, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
        } else {
            Icon(Icons.Rounded.PhotoCamera, contentDescription = null, tint = Color.Black, modifier = Modifier.size(30.dp))
        }
    }
}

/** Botón principal (pausar / reanudar), con un aro como el obturador de una cámara. */
@Composable
private fun MainButton(paused: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(78.dp)
            .border(3.dp, Color.White.copy(alpha = 0.9f), CircleShape)
            .padding(7.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .clickable(onClick = onClick)
            .semantics { contentDescription = if (paused) "Reanudar traducción" else "Pausar traducción" },
    ) {
        Icon(
            imageVector = if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(32.dp),
        )
    }
}
