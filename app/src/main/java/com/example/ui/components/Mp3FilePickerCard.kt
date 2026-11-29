package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.AudioValidationResult
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.KaraokeCyan
import com.example.ui.theme.MintActive
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun Mp3FilePickerCard(
    validationState: AudioValidationResult,
    isProcessing: Boolean,
    onFilePicked: (Uri) -> Unit,
    onConfirmValidatedFile: (AudioValidationResult.Valid) -> Unit,
    onClearValidation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mp3PickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onFilePicked(uri)
        }
    }

    val borderColor = when (validationState) {
        is AudioValidationResult.Valid -> MintActive.copy(alpha = 0.7f)
        is AudioValidationResult.Invalid -> ErrorCrimson.copy(alpha = 0.8f)
        AudioValidationResult.Validating -> KaraokeCyan.copy(alpha = 0.7f)
        AudioValidationResult.Idle -> StudioOutline
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("mp3_file_picker_card"),
        shape = RoundedCornerShape(18.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Local MP3 File Picker",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Validates audio stream & sample rate before karaoke processing",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }

                Button(
                    onClick = {
                        mp3PickerLauncher.launch(arrayOf("audio/mpeg", "audio/mp3", "audio/*"))
                    },
                    enabled = !isProcessing && validationState !is AudioValidationResult.Validating,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mp3_picker_browse_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KaraokeCyan,
                        contentColor = StudioObsidian
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.AudioFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Browse MP3", fontWeight = FontWeight.Bold)
                }
            }

            when (validationState) {
                AudioValidationResult.Idle -> Unit
                AudioValidationResult.Validating -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.testTag("mp3_validation_loading")
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = KaraokeCyan
                        )
                        Text(
                            text = "Validating audio format and stream...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KaraokeCyan
                        )
                    }
                }
                is AudioValidationResult.Valid -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MintActive.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, MintActive.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mp3_validation_success")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Valid audio file",
                                    tint = MintActive,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = validationState.fileName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Text(
                                text = "Verified ${validationState.mimeType} · ${validationState.sampleRate} Hz · ${formatTimestamp(validationState.durationMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MintActive
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = onClearValidation) {
                                    Text("Clear", color = TextSecondary)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = { onConfirmValidatedFile(validationState) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("mp3_process_validated_button"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MintActive,
                                        contentColor = StudioObsidian
                                    )
                                ) {
                                    Text("Configure & Import", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                is AudioValidationResult.Invalid -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ErrorCrimson.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, ErrorCrimson.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mp3_validation_error")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = "Invalid audio file",
                                tint = ErrorCrimson,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Invalid file: ${validationState.fileName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ErrorCrimson,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = validationState.reason,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                            }
                            TextButton(onClick = onClearValidation) {
                                Text("Dismiss", color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}
