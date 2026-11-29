package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.LyricLine
import com.example.model.LyricWord
import com.example.model.LyricsSyncState
import com.example.model.SyncedLyrics
import com.example.ui.theme.KaraokeCyan
import com.example.ui.theme.LyricGold
import com.example.ui.theme.OriginalCoral
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurfaceBright
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KaraokeStageLyrics(
    syncedLyrics: SyncedLyrics?,
    positionMs: Long,
    lyricOffsetMs: Long,
    syncState: LyricsSyncState,
    songLanguage: String,
    onSeekToMs: (Long) -> Unit,
    onOpenSyncSheet: () -> Unit,
    onShiftLyricOffset: (Long) -> Unit,
    onResetLyricOffset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectivePosMs = (positionMs + lyricOffsetMs).coerceAtLeast(0L)

    if (syncState is LyricsSyncState.Syncing) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                CircularProgressIndicator(color = KaraokeCyan)
                Text(
                    text = "Listening & Syncing Words (${syncState.language})...",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Transcribing vocals and aligning millisecond timestamps for real-time highlighting.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    if (syncedLyrics == null || syncedLyrics.lines.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = StudioSurfaceElevated,
                border = BorderStroke(1.dp, StudioOutline)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Translate,
                        contentDescription = null,
                        tint = KaraokeCyan,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = stringResource(R.string.no_lyrics_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.no_lyrics_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    if (syncState is LyricsSyncState.Error) {
                        Text(
                            text = syncState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                    Button(
                        onClick = onOpenSyncSheet,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("open_lyric_sync_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KaraokeCyan,
                            contentColor = StudioObsidian
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(text = "Find & Sync Lyrics ($songLanguage)")
                    }
                }
            }
        }
        return
    }

    val lines = syncedLyrics.lines
    val activeLineIndex by remember(lines, effectivePosMs) {
        derivedStateOf {
            var match = -1
            for (i in lines.indices) {
                val line = lines[i]
                if (effectivePosMs in line.startMs..line.endMs) {
                    match = i
                    break
                }
                if (effectivePosMs > line.endMs) {
                    match = i
                }
            }
            match
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(activeLineIndex) {
        if (activeLineIndex >= 0) {
            val target = (activeLineIndex - 1).coerceAtLeast(0)
            listState.animateScrollToItem(target)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Stage calibration & language bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = StudioSurfaceBright,
                    modifier = Modifier.clickable { onShiftLyricOffset(-200L) }
                ) {
                    Text(
                        text = "-0.2s",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = StudioSurfaceBright,
                    modifier = Modifier.clickable { onResetLyricOffset() }
                ) {
                    val sign = if (lyricOffsetMs > 0) "+" else ""
                    Text(
                        text = "Sync ${sign}${lyricOffsetMs}ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (lyricOffsetMs == 0L) TextMuted else LyricGold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = StudioSurfaceBright,
                    modifier = Modifier.clickable { onShiftLyricOffset(200L) }
                ) {
                    Text(
                        text = "+0.2s",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            TextButton(
                onClick = onOpenSyncSheet,
                modifier = Modifier.testTag("resync_lyrics_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Translate,
                    contentDescription = null,
                    tint = KaraokeCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = syncedLyrics.language.ifBlank { songLanguage },
                    color = KaraokeCyan,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        if (syncState is LyricsSyncState.Error) {
            Text(
                text = syncState.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("lyrics_teleprompter_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(lines) { index, line ->
                val isCurrentLine = effectivePosMs in line.startMs..line.endMs
                val isPastLine = effectivePosMs > line.endMs
                val isNextLine = index == activeLineIndex + 1

                LyricLineCard(
                    line = line,
                    effectivePosMs = effectivePosMs,
                    isCurrentLine = isCurrentLine,
                    isPastLine = isPastLine,
                    isNextLine = isNextLine,
                    onClick = { onSeekToMs(line.startMs) }
                )
            }

            item {
                Spacer(modifier = Modifier.height(48.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LyricLineCard(
    line: LyricLine,
    effectivePosMs: Long,
    isCurrentLine: Boolean,
    isPastLine: Boolean,
    isNextLine: Boolean,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = when {
            isCurrentLine -> StudioSurfaceBright.copy(alpha = 0.95f)
            isNextLine -> StudioSurfaceElevated.copy(alpha = 0.65f)
            else -> Color.Transparent
        },
        label = "lineBg"
    )
    val scale by animateFloatAsState(
        targetValue = if (isCurrentLine) 1.02f else 1f,
        animationSpec = spring(stiffness = 380f),
        label = "lineScale"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        border = if (isCurrentLine) {
            BorderStroke(
                width = 1.dp,
                brush = Brush.horizontalGradient(listOf(KaraokeCyan.copy(alpha = 0.7f), OriginalCoral.copy(alpha = 0.7f)))
            )
        } else {
            null
        }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = formatTimestamp(line.startMs),
                style = MaterialTheme.typography.labelSmall,
                color = if (isCurrentLine) KaraokeCyan else TextMuted
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                line.words.forEach { word ->
                    KaraokeWordToken(
                        word = word,
                        effectivePosMs = effectivePosMs,
                        isCurrentLine = isCurrentLine,
                        isPastLine = isPastLine
                    )
                }
            }
        }
    }
}

@Composable
private fun KaraokeWordToken(
    word: LyricWord,
    effectivePosMs: Long,
    isCurrentLine: Boolean,
    isPastLine: Boolean
) {
    val isWordActive = effectivePosMs in word.startMs..word.endMs
    val isWordSung = effectivePosMs > word.endMs

    val wordScale by animateFloatAsState(
        targetValue = if (isWordActive) 1.12f else 1.0f,
        animationSpec = spring(stiffness = 550f, dampingRatio = 0.7f),
        label = "wordScale"
    )

    val textColor by animateColorAsState(
        targetValue = when {
            isWordActive -> LyricGold
            isWordSung && isCurrentLine -> KaraokeCyan
            isPastLine -> TextSecondary.copy(alpha = 0.45f)
            isCurrentLine -> TextPrimary
            else -> TextSecondary.copy(alpha = 0.72f)
        },
        label = "wordColor"
    )

    Box(
        modifier = Modifier
            .scale(wordScale)
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (isWordActive) {
                    LyricGold.copy(alpha = 0.16f)
                } else {
                    Color.Transparent
                }
            )
            .padding(horizontal = if (isWordActive) 6.dp else 1.dp, vertical = 2.dp)
    ) {
        Text(
            text = word.word,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = if (isCurrentLine) 23.sp else 18.sp,
                lineHeight = if (isCurrentLine) 30.sp else 24.sp,
                fontWeight = when {
                    isWordActive -> FontWeight.Bold
                    isCurrentLine -> FontWeight.SemiBold
                    else -> FontWeight.Medium
                }
            ),
            color = textColor
        )
    }
}
