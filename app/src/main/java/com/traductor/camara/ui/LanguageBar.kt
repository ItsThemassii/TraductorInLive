package com.traductor.camara.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.traductor.camara.language.Language
import com.traductor.camara.ui.theme.GlassBorder
import com.traductor.camara.ui.theme.GlassColor

/** Barra "Idioma origen ⇄ Idioma destino" con fondo translúcido sobre la cámara. */
@Composable
fun LanguageBar(
    source: Language,
    target: Language,
    canSwap: Boolean,
    onSourceClick: () -> Unit,
    onTargetClick: () -> Unit,
    onSwap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(GlassColor)
            .border(1.dp, GlassBorder, shape)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LanguageChip(source.name, "Idioma de origen: ${source.name}", onSourceClick)
        IconButton(onClick = onSwap, enabled = canSwap) {
            Icon(
                imageVector = Icons.Rounded.SwapHoriz,
                contentDescription = "Intercambiar idiomas",
                tint = if (canSwap) MaterialTheme.colorScheme.primary else Color(0x66FFFFFF),
            )
        }
        LanguageChip(target.name, "Idioma de destino: ${target.name}", onTargetClick)
    }
}

@Composable
private fun LanguageChip(label: String, description: String, onClick: () -> Unit) {
    Text(
        text = label,
        color = Color.White,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .widthIn(min = 92.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}
