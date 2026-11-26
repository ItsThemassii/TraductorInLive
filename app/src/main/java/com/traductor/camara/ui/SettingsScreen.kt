package com.traductor.camara.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.traductor.camara.settings.AccentColor
import com.traductor.camara.settings.AnalysisQuality
import com.traductor.camara.settings.AppSettings
import com.traductor.camara.settings.OrientationMode
import com.traductor.camara.settings.OverlayColors
import com.traductor.camara.settings.OverlayFont
import com.traductor.camara.ui.theme.fontFamily
import com.traductor.camara.viewmodel.CameraViewModel
import kotlin.math.roundToInt

/**
 * Pantalla de ajustes. Con [appearanceOnly] muestra solo la sección de Personalización.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: CameraViewModel,
    appearanceOnly: Boolean,
    onBack: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var picker by remember { mutableStateOf<LanguageSide?>(null) }
    val update = viewModel::updateSettings

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (appearanceOnly) "Personalización" else "Ajustes") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            if (!appearanceOnly) {
                item {
                    Section("Idiomas") {
                        NavRow("Traducir de", ui.source.name) { picker = LanguageSide.SOURCE }
                        RowDivider()
                        NavRow("Traducir a", ui.target.name) { picker = LanguageSide.TARGET }
                    }
                }
                item {
                    Section("Traducción") {
                        SwitchRow(
                            title = "Omitir marcas y enlaces",
                            subtitle = "No traduce nombres como Facebook o YouTube ni direcciones web",
                            checked = settings.skipBrands,
                        ) { value -> update { it.copy(skipBrands = value) } }
                        RowDivider()
                        SwitchRow(
                            title = "Omitir texto ya traducido",
                            subtitle = "Ignora el texto que ya está en ${ui.target.name.lowercase()}",
                            checked = settings.skipTargetLanguage,
                        ) { value -> update { it.copy(skipTargetLanguage = value) } }
                    }
                }
                item {
                    Section("Cámara") {
                        ChoiceRow(
                            title = "Orientación",
                            subtitle = "Automática sigue el giro del teléfono",
                            selected = settings.orientation,
                            options = OrientationMode.entries,
                            label = { it.label },
                        ) { value -> update { it.copy(orientation = value) } }
                        RowDivider()
                        ChoiceRow(
                            title = "Calidad de lectura",
                            subtitle = null,
                            selected = settings.quality,
                            options = AnalysisQuality.entries,
                            label = { it.label },
                        ) { value -> update { it.copy(quality = value) } }
                        RowDivider()
                        SwitchRow(
                            title = "Mantener la pantalla encendida",
                            subtitle = "Mientras la cámara está abierta",
                            checked = settings.keepScreenOn,
                        ) { value -> update { it.copy(keepScreenOn = value) } }
                    }
                }
            }

            item { AppearanceSection(settings, update) }

            if (!appearanceOnly) {
                item {
                    Section("Privacidad") {
                        InfoRow(
                            icon = Icons.Rounded.Lock,
                            title = "Las imágenes nunca se guardan",
                            body = "Cada fotograma se procesa en memoria y se descarta al instante. " +
                                "El reconocimiento y la traducción se hacen en tu teléfono; " +
                                "internet solo se usa para descargar cada idioma la primera vez.",
                        )
                    }
                }
                item {
                    Section("Acerca de") {
                        InfoRow(
                            icon = Icons.Rounded.Info,
                            title = "Traductor en vivo",
                            body = "Versión ${appVersion()}",
                        )
                    }
                }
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
}

@Composable
private fun AppearanceSection(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit) {
    Section("Personalización") {
        OverlayPreview(settings)
        ChoiceRow(
            title = "Colores de la traducción",
            subtitle = null,
            selected = settings.overlayColors,
            options = OverlayColors.entries,
            label = { it.label },
        ) { value -> update { it.copy(overlayColors = value) } }
        RowDivider()
        SliderRow(
            title = "Opacidad del fondo",
            value = settings.overlayOpacity,
        ) { value -> update { it.copy(overlayOpacity = value) } }
        RowDivider()
        ChoiceRow(
            title = "Tipo de letra",
            subtitle = null,
            selected = settings.overlayFont,
            options = OverlayFont.entries,
            label = { it.label },
        ) { value -> update { it.copy(overlayFont = value) } }
        RowDivider()
        SwitchRow(
            title = "Letra en negrita",
            subtitle = null,
            checked = settings.boldText,
        ) { value -> update { it.copy(boldText = value) } }
        RowDivider()
        AccentRow(settings.accent) { value -> update { it.copy(accent = value) } }
    }
}

/** Muestra cómo se verá una traducción sobre un letrero con los ajustes actuales. */
@Composable
private fun OverlayPreview(settings: AppSettings) {
    val (background, textColor) = when (settings.overlayColors) {
        OverlayColors.SIGN -> Color(0xFF2F6B4F) to Color(0xFFF4F1E8)
        OverlayColors.LIGHT -> Color(0xFFF8F9FA) to Color(0xFF202124)
        OverlayColors.DARK -> Color(0xFF202124) to Color(0xFFF8F9FA)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .height(120.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF2F6B4F), Color(0xFF24563F)))),
    ) {
        // Texto original del "letrero", que se ve a través según la opacidad
        Text(
            text = "Have a good weekend!",
            color = Color(0xFFF4F1E8),
            fontSize = 22.sp,
            fontStyle = FontStyle.Italic,
            fontFamily = FontFamily.Serif,
        )
        Text(
            text = "¡Buen fin de semana!",
            color = textColor,
            fontSize = 22.sp,
            fontFamily = settings.overlayFont.fontFamily(settings.boldText),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(background.copy(alpha = settings.overlayOpacity))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

// ---------- Componentes de la pantalla de ajustes ----------

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
        ) { content() }
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun RowTexts(title: String, subtitle: String?, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        RowTexts(title, subtitle, Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun NavRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun <T> ChoiceRow(
    title: String,
    subtitle: String?,
    selected: T,
    options: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            RowTexts(title, subtitle, Modifier.weight(1f).padding(end = 12.dp))
            Text(
                text = label(selected).substringBefore(" ·"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Icon(Icons.Rounded.UnfoldMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(16.dp),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(label(option)) },
                    trailingIcon = {
                        if (option == selected) {
                            Icon(Icons.Rounded.Check, contentDescription = "Seleccionado", tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun SliderRow(title: String, value: Float, onChange: (Float) -> Unit) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                text = "${(value * 100).roundToInt()} %",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(value = value, onValueChange = onChange, valueRange = 0.5f..1f)
    }
}

@Composable
private fun AccentRow(selected: AccentColor, onSelect: (AccentColor) -> Unit) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text("Color de la app", style = MaterialTheme.typography.bodyLarge)
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(top = 12.dp),
        ) {
            AccentColor.entries.forEach { accent ->
                val isSelected = accent == selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(accent.argb))
                        .border(
                            width = if (isSelected) 3.dp else 0.dp,
                            color = if (isSelected) Color.White else Color.Transparent,
                            shape = CircleShape,
                        )
                        .clickable { onSelect(accent) }
                        .semantics { contentDescription = "Color ${accent.label}" },
                ) {
                    if (isSelected) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = Color(0xFF0C0E13))
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(icon: ImageVector, title: String, body: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    return remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "—"
    }
}
