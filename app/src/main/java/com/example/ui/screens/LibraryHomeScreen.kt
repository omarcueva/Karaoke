package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioValidationResult
import com.example.model.AudioOutputDevice
import com.example.model.ImportProgress
import com.example.model.SongProject
import com.example.ui.components.ImportConfigurationDialog
import com.example.ui.components.Mp3FilePickerCard
import com.example.ui.components.deviceIconFor
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.KaraokeCyan
import com.example.ui.theme.KaraokeCyanDim
import com.example.ui.theme.OriginalCoral
import com.example.ui.theme.OriginalCoralDim
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceBright
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryHomeScreen(
    songs: List<SongProject>,
    outputDevices: List<AudioOutputDevice>,
    importProgress: ImportProgress,
    fileValidationState: AudioValidationResult,
    statusMessage: String?,
    onClearStatusMessage: () -> Unit,
    onClearImportError: () -> Unit,
    onRefreshDevices: () -> Unit,
    onValidateMp3: (Uri) -> Unit,
    onClearValidation: () -> Unit,
    onImportMp3: (uri: Uri, language: String, vocalSuppression: Float, autoSyncLyrics: Boolean) -> Unit,
    onOpenSong: (Long) -> Unit,
    onDeleteSong: (SongProject) -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingPickedUri by remember { mutableStateOf<Uri?>(null) }
    var pendingFileName by remember { mutableStateOf("Selected Track.mp3") }

    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(statusMessage)
            onClearStatusMessage()
        }
    }

    val mp3PickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onValidateMp3(uri)
        }
    }

    val isProcessing = importProgress is ImportProgress.Decoding ||
        importProgress is ImportProgress.SeparatingVocals ||
        importProgress is ImportProgress.SyncingLyrics

    Scaffold(
        containerColor = StudioObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!isProcessing) {
                ExtendedFloatingActionButton(
                    onClick = {
                        mp3PickerLauncher.launch(arrayOf("audio/mpeg", "audio/mp3", "audio/*"))
                    },
                    containerColor = KaraokeCyan,
                    contentColor = StudioObsidian,
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.AudioFile,
                            contentDescription = null
                        )
                    },
                    text = {
                        Text(
                            text = stringResource(R.string.import_mp3),
                            fontWeight = FontWeight.Bold
                        )
                    },
                    modifier = Modifier.testTag("import_mp3_fab")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 820.dp)
                    .fillMaxSize()
                    .testTag("library_song_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Hero Stage Header
                item {
                    HeroStageBannerCard(
                        onPickMp3 = {
                            mp3PickerLauncher.launch(arrayOf("audio/mpeg", "audio/mp3", "audio/*"))
                        },
                        isProcessing = isProcessing
                    )
                }

                // Dedicated MP3 File Picker & Validator
                item {
                    Mp3FilePickerCard(
                        validationState = fileValidationState,
                        isProcessing = isProcessing,
                        onFilePicked = onValidateMp3,
                        onConfirmValidatedFile = { valid ->
                            pendingFileName = valid.fileName
                            pendingPickedUri = valid.uri
                        },
                        onClearValidation = onClearValidation
                    )
                }

                // Connected Audio Output Hardware Strip
                item {
                    ConnectedOutputsStrip(
                        devices = outputDevices,
                        onRefresh = onRefreshDevices
                    )
                }

                // Active Processing Progress Card
                if (importProgress !is ImportProgress.Idle) {
                    item {
                        ProcessingStatusCard(
                            progress = importProgress,
                            onDismissError = onClearImportError
                        )
                    }
                }

                // Section Title
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Studio Tracks (${songs.size})",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "DUAL-OUTPUT READY",
                            style = MaterialTheme.typography.labelSmall,
                            color = KaraokeCyan
                        )
                    }
                }

                if (songs.isEmpty()) {
                    item {
                        EmptyLibraryCard(
                            onPickMp3 = {
                                mp3PickerLauncher.launch(arrayOf("audio/mpeg", "audio/mp3", "audio/*"))
                            }
                        )
                    }
                } else {
                    items(songs, key = { it.id }) { song ->
                        SongProjectCard(
                            song = song,
                            onClick = { onOpenSong(song.id) },
                            onDelete = { onDeleteSong(song) }
                        )
                    }
                }
            }
        }
    }

    pendingPickedUri?.let { uri ->
        ImportConfigurationDialog(
            selectedFileName = pendingFileName,
            onDismiss = { pendingPickedUri = null },
            onConfirm = { language, vocalSuppression, autoSync ->
                pendingPickedUri = null
                onImportMp3(uri, language, vocalSuppression, autoSync)
            }
        )
    }
}

@Composable
private fun HeroStageBannerCard(
    onPickMp3: () -> Unit,
    isProcessing: Boolean
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_stage_banner),
                contentDescription = "SplitStage audio console backdrop",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                StudioObsidian.copy(alpha = 0.40f),
                                StudioObsidian.copy(alpha = 0.92f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = KaraokeCyanDim.copy(alpha = 0.85f)
                    ) {
                        Text(
                            text = "SPLITSTAGE STUDIO",
                            style = MaterialTheme.typography.labelMedium,
                            color = KaraokeCyan,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = OriginalCoralDim.copy(alpha = 0.85f)
                    ) {
                        Text(
                            text = "2-DEVICE ROUTING",
                            style = MaterialTheme.typography.labelMedium,
                            color = OriginalCoral,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Turn any MP3 into a Dual-Output Karaoke Stage",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = onPickMp3,
                            enabled = !isProcessing,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("hero_import_mp3_button"),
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
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Choose MP3 File")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectedOutputsStrip(
    devices: List<AudioOutputDevice>,
    onRefresh: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Detected Audio Outputs (${devices.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("refresh_audio_devices_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh audio outputs",
                        tint = KaraokeCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                devices.take(3).forEach { dev ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StudioSurfaceBright
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = deviceIconFor(dev),
                                contentDescription = null,
                                tint = when {
                                    dev.isBluetooth -> KaraokeCyan
                                    dev.isWired -> OriginalCoral
                                    else -> TextSecondary
                                },
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = dev.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProcessingStatusCard(
    progress: ImportProgress,
    onDismissError: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (progress is ImportProgress.Error) MaterialTheme.colorScheme.error else KaraokeCyan
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("processing_status_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (progress) {
                is ImportProgress.Decoding -> {
                    Text(
                        text = "Decoding MP3 to Stereo PCM... ${progress.percent}%",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    LinearProgressIndicator(
                        progress = { progress.percent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = OriginalCoral,
                        trackColor = StudioOutline
                    )
                }
                is ImportProgress.SeparatingVocals -> {
                    Text(
                        text = "Removing Center Vocals (Karaoke DSP)... ${progress.percent}%",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    LinearProgressIndicator(
                        progress = { progress.percent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = KaraokeCyan,
                        trackColor = StudioOutline
                    )
                }
                is ImportProgress.SyncingLyrics -> {
                    Text(
                        text = "Finding & Syncing ${progress.language} Lyrics...",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = KaraokeCyan,
                        trackColor = StudioOutline
                    )
                }
                is ImportProgress.Error -> {
                    Text(
                        text = "Processing Failed",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = progress.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    TextButton(onClick = onDismissError) {
                        Text("Dismiss", color = KaraokeCyan)
                    }
                }
                ImportProgress.Idle -> Unit
            }
        }
    }
}

@Composable
private fun EmptyLibraryCard(onPickMp3: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.LibraryMusic,
                contentDescription = null,
                tint = KaraokeCyan,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = stringResource(R.string.empty_library_title),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Text(
                text = stringResource(R.string.empty_library_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onPickMp3,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("empty_state_import_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KaraokeCyan,
                    contentColor = StudioObsidian
                )
            ) {
                Text("Select an MP3 Track")
            }
        }
    }
}

@Composable
private fun SongProjectCard(
    song: SongProject,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("song_card_${song.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(listOf(KaraokeCyanDim, OriginalCoralDim))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Open ${song.title}",
                    tint = TextPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BadgeChip(text = formatTimestamp(song.durationMs), color = KaraokeCyan)
                    BadgeChip(text = song.language, color = OriginalCoral)
                    val lyricCount = song.syncedLyrics?.lines?.size ?: 0
                    if (lyricCount > 0) {
                        BadgeChip(text = "$lyricCount synced lines", color = Color(0xFF34F5C5))
                    }
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("delete_song_${song.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = stringResource(R.string.delete_track_desc),
                    tint = TextMuted
                )
            }
        }
    }
}

@Composable
private fun BadgeChip(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}
