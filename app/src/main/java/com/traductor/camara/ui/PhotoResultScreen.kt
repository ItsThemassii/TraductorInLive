package com.traductor.camara.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.traductor.camara.model.PhotoPhrase
import com.traductor.camara.model.PhotoState
import com.traductor.camara.settings.AppSettings
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Resultado del modo Foto: la foto con la traducción encima de cada renglón.
 * - Pellizcar para acercar, arrastrar para moverse, doble toque para volver.
 * - Tocar un texto muestra el original y la traducción, y permite corregir lo leído.
 * - El botón "Original" muestra la foto sin traducción para comparar.
 */
@Composable
fun PhotoResultScreen(
    state: PhotoState,
    settings: AppSettings,
    onClose: () -> Unit,
    onCorrect: (id: Int, text: String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showTranslation by remember { mutableStateOf(true) }
    var selectedId by remember { mutableStateOf<Int?>(null) }
    var showList by remember { mutableStateOf(false) }

    BackHandler(onBack = onClose)

    val bitmap = when (state) {
        is PhotoState.Working -> state.bitmap
        is PhotoState.Ready -> state.bitmap
        is PhotoState.Failed -> state.bitmap
        PhotoState.None -> null
    }
    val phrases = (state as? PhotoState.Ready)?.phrases.orEmpty()
    val visible = phrases.filter { !it.translation.isNullOrEmpty() }

    fun copy(text: String, message: String) {
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (bitmap != null) {
            PhotoCanvas(
                bitmap = bitmap,
                phrases = phrases,
                showTranslation = showTranslation,
                selectedId = selectedId,
                settings = settings,
                onTapPhrase = { selectedId = it },
            )
        }

        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(140.dp)
                .background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent))),
        )

        // Barra superior: cerrar · original/traducción · lista de textos
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassButton(Icons.Rounded.Close, "Tomar otra foto", size = 48, onClick = onClose)
            Spacer(Modifier.weight(1f))
            if (state is PhotoState.Ready) {
                GlassButton(
                    icon = Icons.Rounded.Translate,
                    description = if (showTranslation) "Ver original" else "Ver traducción",
                    active = showTranslation,
                    size = 48,
                ) { showTranslation = !showTranslation }
                GlassButton(Icons.Rounded.Notes, "Ver todo el texto", size = 48) { showList = true }
            }
        }

        // Mensajes de estado
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 32.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (state) {
                is PhotoState.Working -> {
                    CircularProgressIndicator(color = Color.White)
                    StatusChip(state.message)
                }
                is PhotoState.Ready -> {
                    val message = when {
                        state.translating > 0 -> "Traduciendo… (${phrases.size - state.translating}/${phrases.size})"
                        !showTranslation -> "Mostrando el texto original"
                        visible.isEmpty() -> "No hay nada que traducir: el texto ya está en tu idioma o son marcas"
                        else -> "Toca un texto para verlo o corregirlo"
                    }
                    StatusChip(message)
                }
                is PhotoState.Failed -> {
                    StatusChip(state.message)
                    Button(onClick = onClose) { Text("Tomar otra foto") }
                }
                PhotoState.None -> Unit
            }
        }
    }

    selectedId?.let { id ->
        val phrase = phrases.firstOrNull { it.id == id }
        if (phrase == null) {
            selectedId = null
        } else {
            PhraseDialog(
                phrase = phrase,
                onCopy = { copy(it, "Copiado") },
                onCorrect = { text -> onCorrect(id, text) },
                onDismiss = { selectedId = null },
            )
        }
    }

    if (showList) {
        AllTextSheet(
            phrases = phrases,
            onCopyAll = {
                copy(
                    phrases.joinToString("\n\n") { it.translation?.ifEmpty { it.original } ?: it.original },
                    "Traducción copiada",
                )
            },
            onSelect = { showList = false; selectedId = it },
            onDismiss = { showList = false },
        )
    }
}

/** Foto con zoom y desplazamiento, y las traducciones dibujadas encima en coordenadas de la foto. */
@Composable
private fun PhotoCanvas(
    bitmap: Bitmap,
    phrases: List<PhotoPhrase>,
    showTranslation: Boolean,
    selectedId: Int?,
    settings: AppSettings,
    onTapPhrase: (Int) -> Unit,
) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val renderer = remember { LineRenderer() }
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val outline = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE } }
    var zoom by remember(bitmap) { mutableFloatStateOf(1f) }
    var pan by remember(bitmap) { mutableStateOf(Offset.Zero) }

    // Foto → pantalla: pantalla = origen + escala · punto
    fun fitScale(size: IntSize) = min(size.width / bitmap.width.toFloat(), size.height / bitmap.height.toFloat())
    fun origin(size: IntSize, zoomValue: Float, panValue: Offset): Offset {
        val fit = fitScale(size)
        val center = Offset(size.width / 2f, size.height / 2f)
        val base = Offset((size.width - bitmap.width * fit) / 2f, (size.height - bitmap.height * fit) / 2f)
        return center + (base - center) * zoomValue + panValue
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(bitmap) {
                detectTransformGestures { centroid, panChange, zoomChange, _ ->
                    val newZoom = (zoom * zoomChange).coerceIn(1f, 8f)
                    val fit = fitScale(size)
                    val oldOrigin = origin(size, zoom, pan)
                    // Mantener quieto el punto de la foto que está bajo los dedos
                    val photoPoint = (centroid - oldOrigin) / (fit * zoom)
                    val newOrigin = centroid - photoPoint * (fit * newZoom) + panChange
                    val neutral = origin(size, newZoom, Offset.Zero)
                    zoom = newZoom
                    pan = if (newZoom <= 1.001f) Offset.Zero else newOrigin - neutral
                }
            }
            .pointerInput(bitmap, phrases) {
                detectTapGestures(
                    onDoubleTap = { zoom = 1f; pan = Offset.Zero },
                    onTap = { tap ->
                        val scale = fitScale(size) * zoom
                        val point = (tap - origin(size, zoom, pan)) / scale
                        val hit = phrases.firstOrNull { phrase ->
                            phrase.lines.any { line ->
                                // Llevar el toque al sistema del renglón (que puede estar girado)
                                val rad = Math.toRadians(-line.angle.toDouble())
                                val dx = point.x - line.centerX
                                val dy = point.y - line.centerY
                                val localX = dx * cos(rad) - dy * sin(rad)
                                val localY = dx * sin(rad) + dy * cos(rad)
                                abs(localX) <= line.width / 2f + line.height * 0.3f &&
                                    abs(localY) <= line.height / 2f + line.height * 0.3f
                            }
                        }
                        hit?.let { onTapPhrase(it.id) }
                    },
                )
            },
    ) {
        val intSize = IntSize(size.width.toInt(), size.height.toInt())
        val scale = fitScale(intSize) * zoom
        val o = origin(intSize, zoom, pan)
        renderer.applyStyle(settings)

        withTransform({
            translate(o.x, o.y)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            drawImage(image)
            val canvas = drawContext.canvas.nativeCanvas
            if (showTranslation) {
                phrases.forEach { phrase ->
                    phrase.lines.forEachIndexed { index, line ->
                        val piece = phrase.pieces.getOrNull(index) ?: return@forEachIndexed
                        renderer.drawLine(
                            canvas, piece, line.centerX, line.centerY, line.width, line.height,
                            line.angle, line.backgroundColor, line.textColor,
                        )
                    }
                }
            }
            // Marco del texto seleccionado
            phrases.firstOrNull { it.id == selectedId }?.lines?.forEach { line ->
                outline.color = accent
                outline.strokeWidth = max(2f, 3f / scale)
                canvas.save()
                canvas.rotate(line.angle, line.centerX, line.centerY)
                val halfW = line.width / 2f + line.height * 0.3f
                val halfH = line.height / 2f + line.height * 0.2f
                canvas.drawRoundRect(
                    line.centerX - halfW, line.centerY - halfH, line.centerX + halfW, line.centerY + halfH,
                    line.height * 0.2f, line.height * 0.2f, outline,
                )
                canvas.restore()
            }
        }
    }
}

/** Original y traducción de una frase, con opción de corregir lo que leyó la cámara. */
@Composable
private fun PhraseDialog(
    phrase: PhotoPhrase,
    onCopy: (String) -> Unit,
    onCorrect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by remember(phrase.id) { mutableStateOf(false) }
    var draft by remember(phrase.id, phrase.original) { mutableStateOf(phrase.original) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing) "Corregir texto leído" else "Texto de la foto") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (editing) {
                    Text(
                        "Si la cámara leyó alguna palabra mal, corrígela aquí y se volverá a traducir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(value = draft, onValueChange = { draft = it }, modifier = Modifier.fillMaxWidth())
                } else {
                    Label("Original")
                    Text(phrase.original, style = MaterialTheme.typography.bodyLarge)
                    HorizontalDivider()
                    Label(if (phrase.corrected) "Traducción (texto corregido)" else "Traducción")
                    when {
                        phrase.translation == null -> Text("Traduciendo…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        phrase.translation.isEmpty() -> Text(
                            "No se tradujo: ya está en tu idioma, es una marca o un enlace.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        else -> Text(
                            phrase.translation,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (editing) {
                TextButton(onClick = { onCorrect(draft); editing = false }) { Text("Traducir") }
            } else {
                TextButton(onClick = { onCopy(phrase.translation?.ifEmpty { null } ?: phrase.original) }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Copiar")
                }
            }
        },
        dismissButton = {
            Row {
                if (!editing) {
                    TextButton(onClick = { editing = true }) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Corregir")
                    }
                }
                TextButton(onClick = { if (editing) editing = false else onDismiss() }) {
                    Text(if (editing) "Cancelar" else "Cerrar")
                }
            }
        },
    )
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
}

/** Todo el texto de la foto en una lista: original pequeño y traducción grande. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllTextSheet(
    phrases: List<PhotoPhrase>,
    onCopyAll: () -> Unit,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Texto de la foto", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = onCopyAll) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text("Copiar todo")
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp),
        ) {
            items(phrases, key = { it.id }) { phrase ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(phrase.id) { detectTapGestures { onSelect(phrase.id) } }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        phrase.original,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = when {
                            phrase.translation == null -> "Traduciendo…"
                            phrase.translation.isEmpty() -> "(sin traducir)"
                            else -> phrase.translation
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 24.dp))
            }
        }
    }
}
