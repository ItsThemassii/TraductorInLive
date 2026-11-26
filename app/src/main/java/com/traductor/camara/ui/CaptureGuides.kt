package com.traductor.camara.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.traductor.camara.camera.ZoomInfo
import com.traductor.camara.motion.DeviceOrientation
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Marco del modo Foto: muestra exactamente el área que saldrá en la foto (la vista previa
 * se ajusta a la foto completa), con esquinas que "respiran" suavemente.
 * Al tomar la foto, las esquinas se cierran y la pantalla destella.
 *
 * @param shotKey cambia cada vez que se toma una foto, para lanzar la animación.
 */
@Composable
fun PhotoFrameGuide(landscapeScreen: Boolean, shotKey: Int, modifier: Modifier = Modifier) {
    val breathing = rememberInfiniteTransition(label = "marco")
    val pulse by breathing.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "respirar",
    )
    val shot = remember { Animatable(0f) }
    LaunchedEffect(shotKey) {
        if (shotKey == 0) return@LaunchedEffect
        shot.snapTo(1f)
        shot.animateTo(0f, tween(450, easing = LinearEasing))
    }
    val accent = MaterialTheme.colorScheme.primary

    BoxWithConstraints(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            // Área de la foto: la imagen del sensor (4:3) ajustada a la pantalla
            val photoAspect = if (landscapeScreen) 4f / 3f else 3f / 4f
            val width = min(size.width, size.height * photoAspect)
            val height = width / photoAspect
            val area = Rect(
                Offset((size.width - width) / 2f, (size.height - height) / 2f),
                androidx.compose.ui.geometry.Size(width, height),
            )

            // Esquinas: se acercan un poco al respirar y se cierran al tomar la foto
            val inset = 18.dp.toPx() + pulse * 6.dp.toPx() + shot.value * 28.dp.toPx()
            val arm = 34.dp.toPx()
            val stroke = 3.dp.toPx()
            val color = if (shot.value > 0f) accent else Color.White.copy(alpha = 0.85f)
            val l = area.left + inset
            val t = area.top + inset
            val r = area.right - inset
            val b = area.bottom - inset
            listOf(
                Triple(Offset(l, t), Offset(l + arm, t), Offset(l, t + arm)),
                Triple(Offset(r, t), Offset(r - arm, t), Offset(r, t + arm)),
                Triple(Offset(l, b), Offset(l + arm, b), Offset(l, b - arm)),
                Triple(Offset(r, b), Offset(r - arm, b), Offset(r, b - arm)),
            ).forEach { (corner, horizontal, vertical) ->
                drawLine(color, corner, horizontal, stroke, StrokeCap.Round)
                drawLine(color, corner, vertical, stroke, StrokeCap.Round)
            }

            // Cuadrícula de tercios muy suave, para alinear el texto
            val grid = Color.White.copy(alpha = 0.18f)
            for (i in 1..2) {
                val x = area.left + area.width * i / 3f
                val y = area.top + area.height * i / 3f
                drawLine(grid, Offset(x, area.top), Offset(x, area.bottom), 1.dp.toPx())
                drawLine(grid, Offset(area.left, y), Offset(area.right, y), 1.dp.toPx())
            }

            // Destello al tomar la foto
            if (shot.value > 0f) {
                drawRect(Color.White.copy(alpha = shot.value * 0.55f), area.topLeft, area.size)
                drawRect(accent, area.topLeft, area.size, style = Stroke(stroke))
            }
        }
    }
}

/**
 * Indica si la foto saldrá vertical u horizontal según cómo se sostiene el teléfono.
 * El indicador gira suavemente para quedar siempre derecho a la vista, como en una cámara.
 *
 * @param deviceDegrees cómo se sostiene el teléfono (0, 90, 180, 270)
 * @param displayRotation rotación de la pantalla ([android.view.Surface.ROTATION_0]…)
 */
@Composable
fun OrientationIndicator(deviceDegrees: Int, displayRotation: Int, modifier: Modifier = Modifier) {
    val relative = ((deviceDegrees - DeviceOrientation.degreesOf(displayRotation)) % 360 + 360) % 360
    // Girar siempre por el camino más corto (de 0° a 270° se gira -90°, no +270°)
    val accumulated = remember { floatArrayOf(-relative.toFloat()) }
    val target = remember(relative) {
        var delta = (-relative.toFloat() - accumulated[0]) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        accumulated[0] += delta
        accumulated[0]
    }
    val angle by animateFloatAsState(target, spring(dampingRatio = 0.65f, stiffness = 220f), label = "giro")

    val horizontal = deviceDegrees % 180 != 0
    Row(
        modifier = modifier
            .rotate(angle)
            .clip(RoundedCornerShape(50))
            .background(GlassColorStrong)
            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .semantics { contentDescription = if (horizontal) "La foto saldrá horizontal" else "La foto saldrá vertical" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedContent(
            targetState = horizontal,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) },
            label = "icono",
        ) { isHorizontal ->
            Icon(
                imageVector = if (isHorizontal) Icons.Rounded.StayCurrentLandscape else Icons.Rounded.StayCurrentPortrait,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        // De lado (girado respecto a la pantalla) solo queda el ícono, para no tapar otros textos
        AnimatedVisibility(
            visible = relative % 180 == 0,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally(),
        ) {
            Text(
                text = if (horizontal) "Foto horizontal" else "Foto vertical",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/**
 * Botones de zoom como en la cámara del teléfono (por ejemplo 0.6 · 1x · 2 · 5 · 10),
 * según el rango que permita la cámara de cada teléfono.
 * El botón activo muestra el zoom exacto (por ejemplo "3.2x" al pellizcar).
 */
@Composable
fun ZoomBar(zoom: ZoomInfo, onSelect: (Float) -> Unit, modifier: Modifier = Modifier) {
    val presets = zoomPresets(zoom)
    if (presets.size < 2) return
    // El botón activo es el último que no supera el zoom actual (3.2x se muestra en el botón "2")
    val activeIndex = presets.indexOfLast { it <= zoom.ratio * 1.02f }.coerceAtLeast(0)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(GlassColorStrong)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        presets.forEachIndexed { index, preset ->
            val selected = index == activeIndex
            val scale by animateFloatAsState(if (selected) 1f else 0.82f, label = "zoomBoton")
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color.Black.copy(alpha = 0.55f) else Color.Transparent)
                    .clickable { onSelect(preset) }
                    .semantics { contentDescription = "Zoom ${formatZoom(preset)}" },
            ) {
                Text(
                    text = if (selected) formatZoom(zoom.ratio) + "x" else formatZoom(preset),
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.White,
                    fontSize = (13 * scale).sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

/** Botones de zoom que caben en el rango de la cámara: 0.6 (si hay gran angular), 1, 2, 5, 10. */
private fun zoomPresets(zoom: ZoomInfo): List<Float> {
    val list = mutableListOf<Float>()
    if (zoom.min < 0.95f) list += (zoom.min * 10f).roundToInt() / 10f
    listOf(1f, 2f, 5f, 10f).forEach { if (it <= zoom.max + 0.01f && it >= zoom.min - 0.01f) list += it }
    return list
}

private fun formatZoom(value: Float): String {
    val rounded = (value * 10f).roundToInt() / 10f
    return if (rounded >= 10f || rounded == rounded.toInt().toFloat()) {
        rounded.roundToInt().toString()
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}

/** Fondo de cristal un poco más oscuro, para que los indicadores se lean sobre cualquier imagen. */
private val GlassColorStrong = Color(0xCC121419)
