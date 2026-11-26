package com.traductor.camara.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Un toque para enfocar: posición y un identificador para reiniciar la animación. */
data class FocusTap(val position: Offset, val id: Long)

/** Anillo que se contrae y se desvanece donde se tocó, como en la cámara del teléfono. */
@Composable
fun FocusRing(tap: FocusTap?, modifier: Modifier = Modifier) {
    val scale = remember { Animatable(1f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(tap?.id) {
        if (tap == null) return@LaunchedEffect
        scale.snapTo(1.4f)
        alpha.snapTo(1f)
        launch { scale.animateTo(1f, tween(durationMillis = 250)) }
        kotlinx.coroutines.delay(900)
        alpha.animateTo(0f, tween(durationMillis = 400))
    }

    Canvas(modifier = modifier) {
        val position = tap?.position ?: return@Canvas
        if (alpha.value <= 0f) return@Canvas
        val radius = 34.dp.toPx() * scale.value
        drawCircle(
            color = Color.White.copy(alpha = alpha.value),
            radius = radius,
            center = position,
            style = Stroke(width = 2.dp.toPx()),
        )
        drawCircle(
            color = Color.White.copy(alpha = alpha.value * 0.9f),
            radius = 3.dp.toPx(),
            center = position,
        )
    }
}
