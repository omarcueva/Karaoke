package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.SupportedSongLanguages
import com.example.ui.theme.KaraokeCyan
import com.example.ui.theme.KaraokeCyanDim
import com.example.ui.theme.OriginalCoral
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportConfigurationDialog(
    selectedFileName: String,
    onDismiss: () -> Unit,
    onConfirm: (language: String, vocalSuppression: Float, autoSyncLyrics: Boolean) -> Unit
) {
    var selectedLanguage by remember { mutableStateOf("English") }
    var customLanguage by remember { mutableStateOf("") }
    var vocalSuppression by remember { mutableFloatStateOf(0.95f) }
    var autoSyncLyrics by remember { mutableStateOf(true) }

    val effectiveLanguage = customLanguage.trim().ifBlank { selectedLanguage }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Prepare Karaoke & Lyrics",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = selectedFileName,
                    style = MaterialTheme.typography.labelMedium,
                    color = KaraokeCyan
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Song Language Section
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Translate,
                            contentDescription = null,
                            tint = KaraokeCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Song Language (improves transcription & timing)",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SupportedSongLanguages.presets.forEach { lang ->
                            val selected = customLanguage.isBlank() && selectedLanguage == lang
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedLanguage = lang
                                    customLanguage = ""
                                },
                                label = { Text(lang) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = KaraokeCyanDim,
                                    selectedLabelColor = KaraokeCyan
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = customLanguage,
                        onValueChange = { customLanguage = it },
                        label = { Text("Or type another language") },
                        placeholder = { Text("e.g. Tagalog, Thai, Polish") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_custom_language_input")
                    )
                }

                // Vocal Suppression Slider
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StudioSurfaceElevated,
                    border = BorderStroke(1.dp, StudioOutline)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = OriginalCoral,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Vocal Cancellation",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                            }
                            Text(
                                text = "${(vocalSuppression * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = KaraokeCyan
                            )
                        }
                        Slider(
                            value = vocalSuppression,
                            onValueChange = { vocalSuppression = it },
                            valueRange = 0.6f..1.0f,
                            modifier = Modifier.testTag("import_vocal_suppression_slider"),
                            colors = SliderDefaults.colors(
                                thumbColor = KaraokeCyan,
                                activeTrackColor = KaraokeCyan
                            )
                        )
                        Text(
                            text = "Preserves bass (<175 Hz) and stereo instruments while stripping center vocals.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }

                // Auto-sync toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { autoSyncLyrics = !autoSyncLyrics }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-find & sync lyrics",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Use $effectiveLanguage audio transcription for word highlights",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = autoSyncLyrics,
                        onCheckedChange = { autoSyncLyrics = it },
                        modifier = Modifier.testTag("import_auto_sync_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = StudioObsidian,
                            checkedTrackColor = KaraokeCyan
                        )
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(effectiveLanguage, vocalSuppression, autoSyncLyrics) },
                modifier = Modifier.testTag("confirm_import_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KaraokeCyan,
                    contentColor = StudioObsidian
                )
            ) {
                Text("Create Karaoke")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LyricSyncConfigDialog(
    initialLanguage: String,
    initialLyricsText: String,
    onDismiss: () -> Unit,
    onStartSync: (language: String, customLyrics: String?) -> Unit
) {
    var selectedLanguage by remember {
        mutableStateOf(
            if (SupportedSongLanguages.presets.contains(initialLanguage)) initialLanguage else "English"
        )
    }
    var customLanguage by remember {
        mutableStateOf(
            if (SupportedSongLanguages.presets.contains(initialLanguage)) "" else initialLanguage
        )
    }
    var customLyrics by remember { mutableStateOf(initialLyricsText) }

    val effectiveLanguage = customLanguage.trim().ifBlank { selectedLanguage }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = "Find & Sync Lyrics",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Confirm the song language to maximize word-by-word timing accuracy.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SupportedSongLanguages.presets.forEach { lang ->
                        val selected = customLanguage.isBlank() && selectedLanguage == lang
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedLanguage = lang
                                customLanguage = ""
                            },
                            label = { Text(lang) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = KaraokeCyanDim,
                                selectedLabelColor = KaraokeCyan
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = customLanguage,
                    onValueChange = { customLanguage = it },
                    label = { Text("Custom language (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = customLyrics,
                    onValueChange = { customLyrics = it },
                    label = { Text("Optional reference lyrics to align") },
                    placeholder = { Text("Leave blank to transcribe automatically from the MP3...") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_lyrics_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onStartSync(effectiveLanguage, customLyrics.trim().ifBlank { null }) },
                modifier = Modifier.testTag("start_lyric_sync_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KaraokeCyan,
                    contentColor = StudioObsidian
                )
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text("Sync Now")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}
