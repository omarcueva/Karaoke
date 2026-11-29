package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.KaraokeCyan
import com.example.ui.theme.OriginalCoral
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.TextSecondary

@Composable
fun WaveformScrubber(
    waveformBars: List<Float>,
    positionMs: Long,
    durationMs: Long,
    onSeekMs: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val progress = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val bars = if (waveformBars.isEmpty()) List(64) { 0.3f } else waveformBars

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("waveform_scrubber")
                .pointerInput(safeDuration) {
                    detectTapGestures { offset ->
                        val fraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSeekMs((fraction * safeDuration).toLong())
                    }
                }
                .pointerInput(safeDuration) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val fraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSeekMs((fraction * safeDuration).toLong())
                    }
                }
        ) {
            val count = bars.size
            val gap = 3.dp.toPx()
            val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
            val centerY = size.height / 2f
            val maxBarHeight = size.height * 0.88f

            val activeBrush = Brush.verticalGradient(
                colors = listOf(KaraokeCyan, OriginalCoral)
            )

            bars.forEachIndexed { idx, amp ->
                val x = idx * (barWidth + gap)
                val barFraction = idx.toFloat() / count.toFloat()
                val h = (amp.coerceIn(0.1f, 1f) * maxBarHeight).coerceAtLeast(4.dp.toPx())
                val top = centerY - h / 2f

                if (barFraction <= progress) {
                    drawRoundRect(
                        brush = activeBrush,
                        topLeft = Offset(x, top),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                } else {
                    drawRoundRect(
                        color = StudioOutline.copy(alpha = 0.75f),
                        topLeft = Offset(x, top),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }
            }

            // Playhead needle
            val playheadX = progress * size.width
            drawLine(
                color = KaraokeCyan,
                start = Offset(playheadX, 2.dp.toPx()),
                end = Offset(playheadX, size.height - 2.dp.toPx()),
                strokeWidth = 2.dp.toPx()
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatTimestamp(positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = KaraokeCyan
            )
            Text(
                text = formatTimestamp(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
        }
    }
}

fun formatTimestamp(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}
