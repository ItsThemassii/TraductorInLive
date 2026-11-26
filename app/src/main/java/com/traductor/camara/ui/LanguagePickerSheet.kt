package com.traductor.camara.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.traductor.camara.language.Language
import com.traductor.camara.language.Languages

enum class LanguageSide { SOURCE, TARGET }

/** Hoja para elegir el idioma de origen o de destino. */
@Composable
fun LanguagePicker(
    side: LanguageSide,
    source: Language,
    target: Language,
    onSelectSource: (Language) -> Unit,
    onSelectTarget: (Language) -> Unit,
    onDismiss: () -> Unit,
) {
    LanguagePickerSheet(
        title = if (side == LanguageSide.SOURCE) "Traducir de" else "Traducir a",
        options = if (side == LanguageSide.SOURCE) Languages.sources else Languages.targets,
        selected = if (side == LanguageSide.SOURCE) source else target,
        onSelect = {
            if (side == LanguageSide.SOURCE) onSelectSource(it) else onSelectTarget(it)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguagePickerSheet(
    title: String,
    options: List<Language>,
    selected: Language,
    onSelect: (Language) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        LazyColumn(modifier = Modifier.navigationBarsPadding()) {
            items(options, key = { it.code }) { language ->
                val isSelected = language == selected
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(language) }
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                ) {
                    Text(
                        text = language.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (isSelected) {
                        Icon(Icons.Rounded.Check, contentDescription = "Seleccionado", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
