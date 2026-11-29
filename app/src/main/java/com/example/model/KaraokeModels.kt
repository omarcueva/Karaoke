package com.example.model

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class LyricWord(
    val word: String,
    val startMs: Long,
    val endMs: Long
)

@JsonClass(generateAdapter = true)
data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<LyricWord>
)

@JsonClass(generateAdapter = true)
data class SyncedLyrics(
    val detectedTitle: String = "",
    val detectedArtist: String = "",
    val language: String = "English",
    val lines: List<LyricLine> = emptyList()
)

data class AudioOutputDevice(
    val id: Int,
    val name: String,
    val typeLabel: String,
    val deviceType: Int,
    val isBluetooth: Boolean,
    val isWired: Boolean,
    val isSpeaker: Boolean
)

data class SongProject(
    val id: Long = 0,
    val title: String,
    val artist: String,
    val language: String,
    val sourceUri: String,
    val originalWavPath: String,
    val karaokeWavPath: String,
    val durationMs: Long,
    val sampleRate: Int,
    val vocalSuppression: Float,
    val waveformBars: List<Float>,
    val syncedLyrics: SyncedLyrics?,
    val createdAt: Long = System.currentTimeMillis()
)

sealed interface ImportProgress {
    data object Idle : ImportProgress
    data class Decoding(val percent: Int) : ImportProgress
    data class SeparatingVocals(val percent: Int) : ImportProgress
    data class SyncingLyrics(val language: String) : ImportProgress
    data class Error(val message: String) : ImportProgress
}

sealed interface LyricsSyncState {
    data object Idle : LyricsSyncState
    data class Syncing(val language: String) : LyricsSyncState
    data class Success(val lyrics: SyncedLyrics) : LyricsSyncState
    data class Error(val message: String) : LyricsSyncState
}

object SupportedSongLanguages {
    val presets = listOf(
        "Auto-Detect",
        "English",
        "Spanish",
        "Japanese",
        "Korean",
        "French",
        "German",
        "Portuguese",
        "Italian",
        "Mandarin Chinese",
        "Hindi",
        "Arabic"
    )
}
