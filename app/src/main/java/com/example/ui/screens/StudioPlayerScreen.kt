package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.DualPlaybackState
import com.example.model.AudioOutputDevice
import com.example.model.LyricsSyncState
import com.example.model.SongProject
import com.example.ui.components.AudioMixerDeckCard
import com.example.ui.components.KaraokeStageLyrics
import com.example.ui.components.LyricSyncConfigDialog
import com.example.ui.components.WaveformScrubber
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
import kotlin.math.roundToInt

@Composable
fun StudioPlayerScreen(
    song: SongProject?,
    playbackState: DualPlaybackState,
    outputDevices: List<AudioOutputDevice>,
    lyricsSyncState: LyricsSyncState,
    lyricOffsetMs: Long,
    isRegeneratingKaraoke: Boolean,
    statusMessage: String?,
    onClearStatusMessage: () -> Unit,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    onSelectOriginalDevice: (Int) -> Unit,
    onSelectKaraokeDevice: (Int) -> Unit,
    onOriginalVolumeChange: (Float) -> Unit,
    onKaraokeVolumeChange: (Float) -> Unit,
    onToggleOriginalMute: () -> Unit,
    onToggleKaraokeMute: () -> Unit,
    onOriginalDelayChange: (Int) -> Unit,
    onKaraokeDelayChange: (Int) -> Unit,
    onRefreshDevices: () -> Unit,
    onAdjustVocalSuppression: (Float) -> Unit,
    onExportKaraoke: (Uri) -> Unit,
    onSyncLyrics: (language: String, customLyrics: String?) -> Unit,
    onShiftLyricOffset: (Long) -> Unit,
    onResetLyricOffset: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showSyncDialog by remember { mutableStateOf(false) }
    var selectedCompactTab by remember { mutableIntStateOf(0) } // 0 = Stage Lyrics, 1 = Dual Audio Mixer

    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(statusMessage)
            onClearStatusMessage()
        }
    }

    BackHandler { onBack() }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/wav")
    ) { destUri ->
        if (destUri != null) {
            onExportKaraoke(destUri)
        }
    }

    Scaffold(
        containerColor = StudioObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (song != null) {
                StudioTransportBar(
                    song = song,
                    playbackState = playbackState,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekToMs = onSeekToMs
                )
            }
        }
    ) { innerPadding ->
        if (song == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = KaraokeCyan)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Studio Top Bar
            StudioHeaderBar(
                song = song,
                onBack = onBack,
                onExport = {
                    val safeTitle = song.title.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    exportLauncher.launch("${safeTitle}_karaoke.wav")
                }
            )

            // Live Dual Route Summary Strip
            DualRouteSummaryStrip(
                originalRoute = playbackState.actualOriginalRoute,
                karaokeRoute = playbackState.actualKaraokeRoute,
                onRefresh = onRefreshDevices,
                onTapRoute = { selectedCompactTab = 1 }
            )

            // Adaptive Stage + Mixer Layout
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val isWideScreen = maxWidth >= 720.dp

                if (isWideScreen) {
                    // Canonical Two-Pane Studio Console (Tablets / Foldables / Landscape)
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        DualMixerConsoleColumn(
                            song = song,
                            playbackState = playbackState,
                            outputDevices = outputDevices,
                            isRegeneratingKaraoke = isRegeneratingKaraoke,
                            onSelectOriginalDevice = onSelectOriginalDevice,
                            onSelectKaraokeDevice = onSelectKaraokeDevice,
                            onOriginalVolumeChange = onOriginalVolumeChange,
                            onKaraokeVolumeChange = onKaraokeVolumeChange,
                            onToggleOriginalMute = onToggleOriginalMute,
                            onToggleKaraokeMute = onToggleKaraokeMute,
                            onOriginalDelayChange = onOriginalDelayChange,
                            onKaraokeDelayChange = onKaraokeDelayChange,
                            onAdjustVocalSuppression = onAdjustVocalSuppression,
                            modifier = Modifier
                                .weight(0.46f)
                                .fillMaxHeight()
                        )

                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = StudioSurface,
                            border = BorderStroke(1.dp, StudioOutline),
                            modifier = Modifier
                                .weight(0.54f)
                                .fillMaxHeight()
                        ) {
                            KaraokeStageLyrics(
                                syncedLyrics = song.syncedLyrics,
                                positionMs = playbackState.positionMs,
                                lyricOffsetMs = lyricOffsetMs,
                                syncState = lyricsSyncState,
                                songLanguage = song.language,
                                onSeekToMs = onSeekToMs,
                                onOpenSyncSheet = { showSyncDialog = true },
                                onShiftLyricOffset = onShiftLyricOffset,
                                onResetLyricOffset = onResetLyricOffset
                            )
                        }
                    }
                } else {
                    // Compact Phone Layout: Segmented Switch between Stage Lyrics & Dual Mixer
                    Column(modifier = Modifier.fillMaxSize()) {
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            SegmentedButton(
                                selected = selectedCompactTab == 0,
                                onClick = { selectedCompactTab = 0 },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                modifier = Modifier.testTag("tab_stage_lyrics"),
                                colors = SegmentedButtonDefaults.colors(
                                    activeContainerColor = KaraokeCyanDim,
                                    activeContentColor = KaraokeCyan,
                                    inactiveContainerColor = StudioSurfaceElevated,
                                    inactiveContentColor = TextSecondary
                                )
                            ) {
                                Text("Synced Lyrics")
                            }
                            SegmentedButton(
                                selected = selectedCompactTab == 1,
                                onClick = { selectedCompactTab = 1 },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                modifier = Modifier.testTag("tab_dual_mixer"),
                                colors = SegmentedButtonDefaults.colors(
                                    activeContainerColor = OriginalCoralDim,
                                    activeContentColor = OriginalCoral,
                                    inactiveContainerColor = StudioSurfaceElevated,
                                    inactiveContentColor = TextSecondary
                                )
                            ) {
                                Text("Dual Output Mixer")
                            }
                        }

                        if (selectedCompactTab == 0) {
                            KaraokeStageLyrics(
                                syncedLyrics = song.syncedLyrics,
                                positionMs = playbackState.positionMs,
                                lyricOffsetMs = lyricOffsetMs,
                                syncState = lyricsSyncState,
                                songLanguage = song.language,
                                onSeekToMs = onSeekToMs,
                                onOpenSyncSheet = { showSyncDialog = true },
                                onShiftLyricOffset = onShiftLyricOffset,
                                onResetLyricOffset = onResetLyricOffset,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        } else {
                            DualMixerConsoleColumn(
                                song = song,
                                playbackState = playbackState,
                                outputDevices = outputDevices,
                                isRegeneratingKaraoke = isRegeneratingKaraoke,
                                onSelectOriginalDevice = onSelectOriginalDevice,
                                onSelectKaraokeDevice = onSelectKaraokeDevice,
                                onOriginalVolumeChange = onOriginalVolumeChange,
                                onKaraokeVolumeChange = onKaraokeVolumeChange,
                                onToggleOriginalMute = onToggleOriginalMute,
                                onToggleKaraokeMute = onToggleKaraokeMute,
                                onOriginalDelayChange = onOriginalDelayChange,
                                onKaraokeDelayChange = onKaraokeDelayChange,
                                onAdjustVocalSuppression = onAdjustVocalSuppression,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSyncDialog && song != null) {
        val existingText = song.syncedLyrics?.lines?.joinToString("\n") { it.text }.orEmpty()
        LyricSyncConfigDialog(
            initialLanguage = song.language,
            initialLyricsText = existingText,
            onDismiss = { showSyncDialog = false },
            onStartSync = { lang, custom ->
                showSyncDialog = false
                onSyncLyrics(lang, custom)
            }
        )
    }
}

@Composable
private fun StudioHeaderBar(
    song: SongProject,
    onBack: () -> Unit,
    onExport: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("studio_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.back_content_desc),
                tint = TextPrimary
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${song.artist} · ${song.language}",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = StudioSurfaceBright,
            border = BorderStroke(1.dp, StudioOutline),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onExport)
                .testTag("export_karaoke_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = stringResource(R.string.export_karaoke),
                    tint = KaraokeCyan,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Save WAV",
                    style = MaterialTheme.typography.labelLarge,
                    color = KaraokeCyan
                )
            }
        }
    }
}

@Composable
private fun DualRouteSummaryStrip(
    originalRoute: String,
    karaokeRoute: String,
    onRefresh: () -> Unit,
    onTapRoute: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = OriginalCoralDim.copy(alpha = 0.55f),
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onTapRoute)
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(
                    text = "ORIGINAL →",
                    style = MaterialTheme.typography.labelSmall,
                    color = OriginalCoral
                )
                Text(
                    text = originalRoute,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = KaraokeCyanDim.copy(alpha = 0.55f),
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onTapRoute)
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(
                    text = "KARAOKE →",
                    style = MaterialTheme.typography.labelSmall,
                    color = KaraokeCyan
                )
                Text(
                    text = karaokeRoute,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(
            onClick = onRefresh,
            modifier = Modifier
                .size(40.dp)
                .testTag("studio_refresh_routes_button")
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = "Refresh output devices",
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun DualMixerConsoleColumn(
    song: SongProject,
    playbackState: DualPlaybackState,
    outputDevices: List<AudioOutputDevice>,
    isRegeneratingKaraoke: Boolean,
    onSelectOriginalDevice: (Int) -> Unit,
    onSelectKaraokeDevice: (Int) -> Unit,
    onOriginalVolumeChange: (Float) -> Unit,
    onKaraokeVolumeChange: (Float) -> Unit,
    onToggleOriginalMute: () -> Unit,
    onToggleKaraokeMute: () -> Unit,
    onOriginalDelayChange: (Int) -> Unit,
    onKaraokeDelayChange: (Int) -> Unit,
    onAdjustVocalSuppression: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingStrength by remember(song.id, song.vocalSuppression) {
        mutableFloatStateOf(song.vocalSuppression)
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AudioMixerDeckCard(
                deckTag = "karaoke",
                title = stringResource(R.string.karaoke_deck_title),
                subtitle = "Instrumental · Center vocals stripped",
                accentColor = KaraokeCyan,
                availableDevices = outputDevices,
                selectedDeviceId = playbackState.selectedKaraokeDeviceId,
                actualRouteLabel = playbackState.actualKaraokeRoute,
                volume = playbackState.karaokeVolume,
                isMuted = playbackState.karaokeMuted,
                delayOffsetMs = playbackState.karaokeDelayMs,
                onSelectDevice = onSelectKaraokeDevice,
                onVolumeChange = onKaraokeVolumeChange,
                onToggleMute = onToggleKaraokeMute,
                onDelayChange = onKaraokeDelayChange
            )
        }

        item {
            AudioMixerDeckCard(
                deckTag = "original",
                title = stringResource(R.string.original_deck_title),
                subtitle = "Full MP3 Mix · Guide vocal track",
                accentColor = OriginalCoral,
                availableDevices = outputDevices,
                selectedDeviceId = playbackState.selectedOriginalDeviceId,
                actualRouteLabel = playbackState.actualOriginalRoute,
                volume = playbackState.originalVolume,
                isMuted = playbackState.originalMuted,
                delayOffsetMs = playbackState.originalDelayMs,
                onSelectDevice = onSelectOriginalDevice,
                onVolumeChange = onOriginalVolumeChange,
                onToggleMute = onToggleOriginalMute,
                onDelayChange = onOriginalDelayChange
            )
        }

        // Vocal Cancellation Re-Process Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = StudioSurfaceElevated,
                border = BorderStroke(1.dp, StudioOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = null,
                                tint = KaraokeCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Vocal Cancellation Strength",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }
                        Text(
                            text = "${(pendingStrength * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = KaraokeCyan
                        )
                    }

                    Slider(
                        value = pendingStrength,
                        onValueChange = { pendingStrength = it },
                        valueRange = 0.6f..1.0f,
                        enabled = !isRegeneratingKaraoke,
                        colors = SliderDefaults.colors(
                            thumbColor = KaraokeCyan,
                            activeTrackColor = KaraokeCyan
                        )
                    )

                    Button(
                        onClick = { onAdjustVocalSuppression(pendingStrength) },
                        enabled = !isRegeneratingKaraoke,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("reprocess_karaoke_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioSurfaceBright,
                            contentColor = KaraokeCyan
                        )
                    ) {
                        if (isRegeneratingKaraoke) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = KaraokeCyan,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Re-building Karaoke WAV...")
                        } else {
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Apply Vocal Reduction")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioTransportBar(
    song: SongProject,
    playbackState: DualPlaybackState,
    onTogglePlayPause: () -> Unit,
    onSeekToMs: (Long) -> Unit
) {
    Surface(
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FilledIconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier
                    .size(54.dp)
                    .testTag("play_pause_button"),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = KaraokeCyan,
                    contentColor = StudioObsidian
                )
            ) {
                Icon(
                    imageVector = if (playbackState.isPlaying) {
                        Icons.Filled.Pause
                    } else {
                        Icons.Filled.PlayArrow
                    },
                    contentDescription = if (playbackState.isPlaying) {
                        stringResource(R.string.pause_content_desc)
                    } else {
                        stringResource(R.string.play_content_desc)
                    },
                    modifier = Modifier.size(30.dp)
                )
            }

            WaveformScrubber(
                waveformBars = song.waveformBars,
                positionMs = playbackState.positionMs,
                durationMs = playbackState.durationMs.coerceAtLeast(song.durationMs),
                onSeekMs = onSeekToMs,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
