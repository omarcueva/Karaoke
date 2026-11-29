package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.DualPlaybackState
import com.example.audio.PlaybackStatus
import com.example.model.SongProject
import com.example.ui.theme.KaraokeCyan
import com.example.ui.theme.KaraokeCyanDim
import com.example.ui.theme.LyricGold
import com.example.ui.theme.OriginalCoral
import com.example.ui.theme.OriginalCoralDim
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceBright
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun PlaybackControlBar(
    song: SongProject,
    playbackState: DualPlaybackState,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val isPlaying = playbackState.status == PlaybackStatus.PLAYING
    val isPaused = playbackState.status == PlaybackStatus.PAUSED
    val isStopped = playbackState.status == PlaybackStatus.STOPPED

    Surface(
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioOutline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("playback_control_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WaveformScrubber(
                waveformBars = song.waveformBars,
                positionMs = playbackState.positionMs,
                durationMs = playbackState.durationMs.coerceAtLeast(song.durationMs),
                onSeekMs = onSeekToMs,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Transport status badge
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = when (playbackState.status) {
                        PlaybackStatus.PLAYING -> KaraokeCyanDim.copy(alpha = 0.7f)
                        PlaybackStatus.PAUSED -> LyricGold.copy(alpha = 0.16f)
                        PlaybackStatus.STOPPED -> StudioSurfaceBright
                    }
                ) {
                    Text(
                        text = when (playbackState.status) {
                            PlaybackStatus.PLAYING -> "PLAYING DUAL MIX"
                            PlaybackStatus.PAUSED -> "PAUSED"
                            PlaybackStatus.STOPPED -> "STOPPED"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = when (playbackState.status) {
                            PlaybackStatus.PLAYING -> KaraokeCyan
                            PlaybackStatus.PAUSED -> LyricGold
                            PlaybackStatus.STOPPED -> TextSecondary
                        },
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("playback_status_badge")
                    )
                }

                // Explicit Play, Pause, and Stop transport buttons
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Play button
                    FilledIconButton(
                        onClick = onPlay,
                        enabled = !isPlaying,
                        modifier = Modifier
                            .size(50.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("play_button"),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = KaraokeCyan,
                            contentColor = StudioObsidian,
                            disabledContainerColor = KaraokeCyanDim.copy(alpha = 0.45f),
                            disabledContentColor = KaraokeCyan
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.play_content_desc),
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    // Pause button
                    FilledIconButton(
                        onClick = onPause,
                        enabled = isPlaying,
                        modifier = Modifier
                            .size(48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("pause_button"),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = LyricGold,
                            contentColor = StudioObsidian,
                            disabledContainerColor = if (isPaused) {
                                LyricGold.copy(alpha = 0.25f)
                            } else {
                                StudioSurfaceBright
                            },
                            disabledContentColor = if (isPaused) LyricGold else TextMuted
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Pause,
                            contentDescription = stringResource(R.string.pause_content_desc),
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    // Stop button
                    FilledIconButton(
                        onClick = onStop,
                        enabled = !isStopped || playbackState.positionMs > 0L,
                        modifier = Modifier
                            .size(48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("stop_button"),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = OriginalCoral,
                            contentColor = StudioObsidian,
                            disabledContainerColor = OriginalCoralDim.copy(alpha = 0.25f),
                            disabledContentColor = TextMuted
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = "Stop playback and reset to start",
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(2.dp))
                }
            }
        }
    }
}
