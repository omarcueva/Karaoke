package com.example.ai

import android.util.Log
import com.example.model.LyricLine
import com.example.model.LyricWord
import com.example.model.SyncedLyrics
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.max

private const val TAG = "LyricSyncRepository"

class LyricSyncRepository {

    private val lyricsSchema = Schema.obj(
        properties = mapOf(
            "detectedTitle" to Schema.string(description = "Song title if identifiable, otherwise the provided title"),
            "detectedArtist" to Schema.string(description = "Artist name if identifiable, otherwise the provided artist"),
            "language" to Schema.string(description = "Language of the song lyrics"),
            "lines" to Schema.array(
                description = "Chronological lyric lines with word-level timestamps",
                items = Schema.obj(
                    properties = mapOf(
                        "startMs" to Schema.integer(description = "Line start timestamp in milliseconds"),
                        "endMs" to Schema.integer(description = "Line end timestamp in milliseconds"),
                        "text" to Schema.string(description = "Full sung text of this line"),
                        "words" to Schema.array(
                            description = "Every word in this line with individual start and end timestamps in ms",
                            items = Schema.obj(
                                properties = mapOf(
                                    "word" to Schema.string(description = "Single word or lyric token"),
                                    "startMs" to Schema.integer(description = "Exact millisecond when this word begins to be sung"),
                                    "endMs" to Schema.integer(description = "Exact millisecond when this word finishes")
                                )
                            )
                        )
                    )
                )
            )
        )
    )

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = lyricsSchema
            }
        )
    }

    suspend fun transcribeAndSyncLyrics(
        audioBytes: ByteArray,
        mimeType: String,
        languageHint: String,
        titleHint: String,
        artistHint: String,
        durationMs: Long,
        customLyricsText: String? = null
    ): SyncedLyrics {
        val languageInstruction = if (languageHint.equals("Auto-Detect", ignoreCase = true) || languageHint.isBlank()) {
            "Automatically detect the primary sung language and transcribe in its native orthography."
        } else {
            "The song is sung in $languageHint. Use $languageHint orthography, vocabulary, and phonetics for maximum transcription and alignment accuracy."
        }

        val customBlock = if (!customLyricsText.isNullOrBlank()) {
            """
            The user also supplied these reference lyrics to align against the audio:
            ---
            $customLyricsText
            ---
            Match these lyrics accurately to the sung audio and generate precise millisecond startMs/endMs timestamps for every line and every single word.
            """.trimIndent()
        } else {
            """
            Listen carefully to the full vocal track in the attached audio, identify or transcribe the complete lyrics, and generate precise millisecond startMs/endMs timestamps for every line and every single word.
            """.trimIndent()
        }

        val prompt = """
            You are a precision karaoke lyric alignment engine.
            Track metadata hints: Title="$titleHint", Artist="$artistHint", Total Duration=${durationMs}ms.
            Language guidance: $languageInstruction

            $customBlock

            Strict timing rules:
            1. Every timestamp (startMs, endMs) MUST be an integer in milliseconds within 0..$durationMs.
            2. Lines must be strictly chronological with startMs <= endMs.
            3. Every word inside a line's `words` array must have accurate startMs and endMs matching when the vocalist sings that exact word in the audio, ordered chronologically.
            4. If there is a long instrumental intro, do NOT start the first word at 0ms unless vocals actually begin at 0ms.
            5. Do not output empty lines or placeholder text.
        """.trimIndent()

        try {
            val response = withTimeout(60_000L) {
                model.generateContent(
                    content {
                        inlineData(audioBytes, mimeType)
                        text(prompt)
                    }
                )
            }
            val jsonText = response.text ?: throw IllegalStateException("Gemini returned an empty lyric response.")
            return parseSyncedLyricsJson(jsonText, languageHint, titleHint, artistHint, durationMs)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Lyric sync timed out", e)
            throw IllegalStateException("Lyric transcription timed out after 60 seconds. Please try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Lyric sync failed", e)
            throw IllegalStateException(e.localizedMessage ?: "Failed to transcribe and sync lyrics.")
        }
    }

    private fun parseSyncedLyricsJson(
        jsonString: String,
        fallbackLanguage: String,
        fallbackTitle: String,
        fallbackArtist: String,
        durationMs: Long
    ): SyncedLyrics {
        val root = JSONObject(jsonString)
        val detectedTitle = root.optString("detectedTitle").ifBlank { fallbackTitle }
        val detectedArtist = root.optString("detectedArtist").ifBlank { fallbackArtist }
        val language = root.optString("language").ifBlank { fallbackLanguage }

        val linesJson = root.optJSONArray("lines")
        val lines = mutableListOf<LyricLine>()
        if (linesJson != null) {
            for (i in 0 until linesJson.length()) {
                val lineObj = linesJson.optJSONObject(i) ?: continue
                val rawText = lineObj.optString("text").trim()
                if (rawText.isBlank()) continue

                val lineStart = lineObj.optLong("startMs", 0L).coerceIn(0L, durationMs.coerceAtLeast(1L))
                val lineEnd = lineObj.optLong("endMs", lineStart + 1500L)
                    .coerceIn(lineStart + 100L, durationMs.coerceAtLeast(lineStart + 100L))

                val wordsJson = lineObj.optJSONArray("words")
                val words = mutableListOf<LyricWord>()
                if (wordsJson != null) {
                    for (w in 0 until wordsJson.length()) {
                        val wObj = wordsJson.optJSONObject(w) ?: continue
                        val wordText = wObj.optString("word").trim()
                        if (wordText.isBlank()) continue
                        val wStart = wObj.optLong("startMs", lineStart).coerceIn(0L, lineEnd)
                        val wEnd = wObj.optLong("endMs", wStart + 250L).coerceIn(wStart + 40L, lineEnd + 200L)
                        words.add(LyricWord(word = wordText, startMs = wStart, endMs = wEnd))
                    }
                }

                // Ensure words are non-empty even if a line had no sub-array
                val finalWords = if (words.isNotEmpty()) {
                    words.sortedBy { it.startMs }
                } else {
                    distributeWordsEvenly(rawText, lineStart, lineEnd)
                }

                lines.add(
                    LyricLine(
                        startMs = lineStart,
                        endMs = lineEnd,
                        text = rawText,
                        words = finalWords
                    )
                )
            }
        }

        if (lines.isEmpty()) {
            throw IllegalStateException("No vocals or lyrics were detected in this audio track.")
        }

        return SyncedLyrics(
            detectedTitle = detectedTitle,
            detectedArtist = detectedArtist,
            language = language,
            lines = lines.sortedBy { it.startMs }
        )
    }

    private fun distributeWordsEvenly(text: String, startMs: Long, endMs: Long): List<LyricWord> {
        val tokens = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()
        val span = max(100L, endMs - startMs)
        val step = span / tokens.size
        return tokens.mapIndexed { idx, token ->
            val wStart = startMs + idx * step
            val wEnd = if (idx == tokens.lastIndex) endMs else (wStart + step)
            LyricWord(token, wStart, max(wStart + 40L, wEnd))
        }
    }
}
