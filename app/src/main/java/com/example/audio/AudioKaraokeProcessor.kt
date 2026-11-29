package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

data class ProcessedAudioResult(
    val title: String,
    val artist: String,
    val originalWavPath: String,
    val karaokeWavPath: String,
    val durationMs: Long,
    val sampleRate: Int,
    val waveformBars: List<Float>
)

data class AiAudioPayload(
    val bytes: ByteArray,
    val mimeType: String
)

sealed interface AudioValidationResult {
    data object Idle : AudioValidationResult
    data object Validating : AudioValidationResult
    data class Valid(
        val uri: Uri,
        val fileName: String,
        val durationMs: Long,
        val sampleRate: Int,
        val mimeType: String
    ) : AudioValidationResult
    data class Invalid(val fileName: String, val reason: String) : AudioValidationResult
}

class AudioKaraokeProcessor(private val context: Context) {

    private val audioDir: File
        get() = File(context.filesDir, "karaoke_tracks").apply { mkdirs() }

    suspend fun validateAudioFile(sourceUri: Uri): AudioValidationResult = withContext(Dispatchers.IO) {
        val fileName = queryDisplayName(sourceUri).ifBlank { "Selected file" }
        val mime = context.contentResolver.getType(sourceUri)?.lowercase().orEmpty()
        val hasMp3Extension = fileName.lowercase().endsWith(".mp3")
        val hasAudioMime = mime.startsWith("audio/")

        if (!hasAudioMime && !hasMp3Extension) {
            return@withContext AudioValidationResult.Invalid(
                fileName = fileName,
                reason = "Selected file is not a valid MP3 or audio file (detected: ${mime.ifBlank { "unknown type" }})."
            )
        }

        val extractor = MediaExtractor()
        val afd = runCatching { context.contentResolver.openAssetFileDescriptor(sourceUri, "r") }.getOrNull()
            ?: return@withContext AudioValidationResult.Invalid(
                fileName = fileName,
                reason = "Unable to open the selected file for reading."
            )

        try {
            extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val trackMime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (trackMime.startsWith("audio/")) {
                    val sampleRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    } else {
                        0
                    }
                    val durationUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                        fmt.getLong(MediaFormat.KEY_DURATION)
                    } else {
                        extractMetadata(sourceUri).durationMs * 1000L
                    }
                    if (sampleRate <= 0) {
                        return@withContext AudioValidationResult.Invalid(
                            fileName = fileName,
                            reason = "Audio stream has an invalid sample rate."
                        )
                    }
                    return@withContext AudioValidationResult.Valid(
                        uri = sourceUri,
                        fileName = fileName,
                        durationMs = (durationUs / 1000L).coerceAtLeast(0L),
                        sampleRate = sampleRate,
                        mimeType = trackMime
                    )
                }
            }
            AudioValidationResult.Invalid(
                fileName = fileName,
                reason = "No playable audio track was found inside this file."
            )
        } catch (e: Exception) {
            AudioValidationResult.Invalid(
                fileName = fileName,
                reason = e.localizedMessage ?: "File header could not be decoded as valid audio."
            )
        } finally {
            runCatching { extractor.release() }
            runCatching { afd.close() }
        }
    }

    suspend fun processMp3ToKaraoke(
        sourceUri: Uri,
        vocalSuppression: Float,
        onDecodeProgress: (Int) -> Unit,
        onSeparateProgress: (Int) -> Unit
    ): ProcessedAudioResult = withContext(Dispatchers.IO) {
        val metadata = extractMetadata(sourceUri)
        val trackId = UUID.randomUUID().toString().take(12)
        val originalFile = File(audioDir, "original_$trackId.wav")
        val karaokeFile = File(audioDir, "karaoke_$trackId.wav")

        val extractor = MediaExtractor()
        val afd = context.contentResolver.openAssetFileDescriptor(sourceUri, "r")
            ?: throw IllegalStateException("Cannot open selected audio file.")

        var sampleRate = 44100
        var channelCount = 2
        var estimatedDurationUs = metadata.durationMs * 1000L

        try {
            extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || inputFormat == null) {
                throw IllegalStateException("No audio track found in the selected file.")
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("Unknown audio MIME type.")
            sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channelCount = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            if (estimatedDurationUs <= 0 && inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                estimatedDurationUs = inputFormat.getLong(MediaFormat.KEY_DURATION)
            }

            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false
            var decodedFrames = 0L
            val chunkPeakSamples = ArrayList<Float>(1024)

            BufferedOutputStream(FileOutputStream(originalFile), 65536).use { origOut ->
                // Write placeholder 44-byte WAV header (stereo 16-bit PCM)
                origOut.write(ByteArray(44))

                val scratchShortBuf = ByteArray(16384)
                while (!sawOutputEos) {
                    if (!sawInputEos) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                sawInputEos = true
                            } else {
                                val pts = extractor.sampleTime
                                codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                extractor.advance()
                                if (estimatedDurationUs > 0) {
                                    val pct = ((pts * 100L) / estimatedDurationUs).toInt().coerceIn(0, 99)
                                    onDecodeProgress(pct)
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = codec.outputFormat
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                outBuf.order(ByteOrder.LITTLE_ENDIAN)

                                val shortCount = bufferInfo.size / 2
                                val frameCount = shortCount / max(1, channelCount)
                                val outBytesNeeded = frameCount * 4 // always store stereo 16-bit WAV
                                val outBytes = if (outBytesNeeded <= scratchShortBuf.size) {
                                    scratchShortBuf
                                } else {
                                    ByteArray(outBytesNeeded)
                                }

                                var peak = 0f
                                var outPos = 0
                                for (f in 0 until frameCount) {
                                    val left = outBuf.short
                                    val right = if (channelCount >= 2) {
                                        val r = outBuf.short
                                        // skip extra channels if surround
                                        for (c in 2 until channelCount) {
                                            outBuf.short
                                        }
                                        r
                                    } else {
                                        left
                                    }
                                    val absAmp = max(abs(left.toInt()), abs(right.toInt())) / 32768f
                                    if (absAmp > peak) peak = absAmp

                                    outBytes[outPos++] = (left.toInt() and 0xFF).toByte()
                                    outBytes[outPos++] = ((left.toInt() ushr 8) and 0xFF).toByte()
                                    outBytes[outPos++] = (right.toInt() and 0xFF).toByte()
                                    outBytes[outPos++] = ((right.toInt() ushr 8) and 0xFF).toByte()
                                }
                                origOut.write(outBytes, 0, outPos)
                                decodedFrames += frameCount
                                chunkPeakSamples.add(peak)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                sawOutputEos = true
                            }
                        }
                    }
                }
            }

            codec.stop()
            codec.release()
            onDecodeProgress(100)

            val pcmDataBytes = decodedFrames * 4L
            writeWavHeader(originalFile, pcmDataBytes, sampleRate, 2, 16)

            // Generate frequency-selective vocal-cancelled Karaoke WAV
            generateKaraokeWavInternal(
                originalWav = originalFile,
                karaokeWav = karaokeFile,
                sampleRate = sampleRate,
                isSourceMono = channelCount == 1,
                suppressionStrength = vocalSuppression,
                onProgress = onSeparateProgress
            )

            val actualDurationMs = if (sampleRate > 0) {
                (decodedFrames * 1000L) / sampleRate
            } else {
                metadata.durationMs
            }

            val waveform = downsampleWaveform(chunkPeakSamples, targetBars = 96)

            ProcessedAudioResult(
                title = metadata.title,
                artist = metadata.artist,
                originalWavPath = originalFile.absolutePath,
                karaokeWavPath = karaokeFile.absolutePath,
                durationMs = actualDurationMs,
                sampleRate = sampleRate,
                waveformBars = waveform
            )
        } finally {
            runCatching { extractor.release() }
            runCatching { afd.close() }
        }
    }

    suspend fun regenerateKaraokeWithStrength(
        originalWavPath: String,
        karaokeWavPath: String,
        sampleRate: Int,
        suppressionStrength: Float,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        val originalFile = File(originalWavPath)
        val karaokeFile = File(karaokeWavPath)
        if (!originalFile.exists()) {
            throw IllegalStateException("Original decoded audio file is missing.")
        }
        generateKaraokeWavInternal(
            originalWav = originalFile,
            karaokeWav = karaokeFile,
            sampleRate = sampleRate,
            isSourceMono = false,
            suppressionStrength = suppressionStrength,
            onProgress = onProgress
        )
    }

    companion object {
        fun processWavFile(
            originalWav: File,
            karaokeWav: File,
            sampleRate: Int,
            isSourceMono: Boolean,
            suppressionStrength: Float,
            onProgress: (Int) -> Unit = {}
        ) {
            generateKaraokeWavInternal(
                originalWav = originalWav,
                karaokeWav = karaokeWav,
                sampleRate = sampleRate,
                isSourceMono = isSourceMono,
                suppressionStrength = suppressionStrength,
                onProgress = onProgress
            )
        }
    }

    suspend fun exportKaraokeWav(karaokeWavPath: String, destinationUri: Uri) = withContext(Dispatchers.IO) {
        val src = File(karaokeWavPath)
        if (!src.exists()) throw IllegalStateException("Karaoke file not found.")
        context.contentResolver.openOutputStream(destinationUri)?.use { out ->
            FileInputStream(src).use { input ->
                input.copyTo(out, bufferSize = 65536)
            }
        } ?: throw IllegalStateException("Cannot write to selected export destination.")
    }

    /**
     * Prepares an audio byte payload strictly under 16 MB for Firebase AI Logic multimodal inference.
     */
    suspend fun prepareAiAudioPayload(sourceUri: Uri, originalWavPath: String): AiAudioPayload =
        withContext(Dispatchers.IO) {
            val maxBytes = 16 * 1024 * 1024
            // 1. Prefer the original MP3 directly if under 16 MB
            val rawMp3 = runCatching {
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    val baos = ByteArrayOutputStream()
                    val buf = ByteArray(16384)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes) {
                            return@use null
                        }
                        baos.write(buf, 0, n)
                    }
                    baos.toByteArray()
                }
            }.getOrNull()

            if (rawMp3 != null && rawMp3.isNotEmpty()) {
                val mime = context.contentResolver.getType(sourceUri)?.takeIf { it.startsWith("audio/") }
                    ?: "audio/mp3"
                return@withContext AiAudioPayload(rawMp3, mime)
            }

            // 2. Fallback: downsample original WAV to 16kHz mono 16-bit WAV (approx 32 KB/sec -> 8 min < 16MB)
            val wavFile = File(originalWavPath)
            val downsampled = downsampleWavToMono16k(wavFile, maxBytes)
            AiAudioPayload(downsampled, "audio/wav")
        }

    private fun generateKaraokeWav(
        originalWav: File,
        karaokeWav: File,
        sampleRate: Int,
        isSourceMono: Boolean,
        suppressionStrength: Float,
        onProgress: (Int) -> Unit
    ) = generateKaraokeWavInternal(originalWav, karaokeWav, sampleRate, isSourceMono, suppressionStrength, onProgress)

    private fun downsampleWavToMono16k(wavFile: File, maxBytes: Int): ByteArray {
        val header = ByteArray(44)
        FileInputStream(wavFile).use { it.read(header) }
        val srcSampleRate = ByteBuffer.wrap(header, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceAtLeast(8000)
        val targetRate = 16000
        val step = max(1, srcSampleRate / targetRate)
        val actualRate = srcSampleRate / step

        val baos = ByteArrayOutputStream()
        baos.write(ByteArray(44))

        DataInputStream(BufferedInputStream(FileInputStream(wavFile), 65536)).use { input ->
            input.skipBytes(44)
            val buf = ByteArray(16384)
            var frameIdx = 0L
            val maxPcmBytes = maxBytes - 44
            var written = 0

            while (written < maxPcmBytes) {
                val n = input.read(buf)
                if (n <= 0) break
                val bb = ByteBuffer.wrap(buf, 0, n - (n % 4)).order(ByteOrder.LITTLE_ENDIAN)
                val frames = bb.remaining() / 4
                for (i in 0 until frames) {
                    val l = bb.short.toInt()
                    val r = bb.short.toInt()
                    if (frameIdx % step == 0L && written + 2 <= maxPcmBytes) {
                        val mono = ((l + r) / 2).coerceIn(-32768, 32767)
                        baos.write(mono and 0xFF)
                        baos.write((mono ushr 8) and 0xFF)
                        written += 2
                    }
                    frameIdx++
                }
            }
        }

        val bytes = baos.toByteArray()
        val pcmLen = bytes.size - 44
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fillWavHeader(bb, pcmLen.toLong(), actualRate, 1, 16)
        return bytes
    }

    private fun writeWavHeader(
        file: File,
        pcmDataBytes: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val header = ByteArray(44)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        fillWavHeader(bb, pcmDataBytes, sampleRate, channels, bitsPerSample)
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(header)
        }
    }

    private fun fillWavHeader(
        bb: ByteBuffer,
        pcmDataBytes: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        bb.put("RIFF".toByteArray(Charsets.US_ASCII))
        bb.putInt((pcmDataBytes + 36L).toInt())
        bb.put("WAVE".toByteArray(Charsets.US_ASCII))
        bb.put("fmt ".toByteArray(Charsets.US_ASCII))
        bb.putInt(16) // PCM fmt chunk size
        bb.putShort(1.toShort()) // AudioFormat = 1 (PCM)
        bb.putShort(channels.toShort())
        bb.putInt(sampleRate)
        bb.putInt(byteRate)
        bb.putShort(blockAlign.toShort())
        bb.putShort(bitsPerSample.toShort())
        bb.put("data".toByteArray(Charsets.US_ASCII))
        bb.putInt(pcmDataBytes.toInt())
    }

    private fun downsampleWaveform(samples: List<Float>, targetBars: Int): List<Float> {
        if (samples.isEmpty()) return List(targetBars) { 0.2f }
        if (samples.size <= targetBars) {
            return samples + List(targetBars - samples.size) { 0.15f }
        }
        val bucketSize = samples.size.toFloat() / targetBars
        val bars = ArrayList<Float>(targetBars)
        var maxPeak = 0.01f
        for (i in 0 until targetBars) {
            val start = (i * bucketSize).toInt()
            val end = min(samples.size, ((i + 1) * bucketSize).toInt().coerceAtLeast(start + 1))
            var rms = 0f
            for (j in start until end) {
                rms += samples[j] * samples[j]
            }
            val value = sqrt(rms / (end - start))
            if (value > maxPeak) maxPeak = value
            bars.add(value)
        }
        return bars.map { (it / maxPeak).coerceIn(0.08f, 1.0f) }
    }

    private data class AudioMetadata(val title: String, val artist: String, val durationMs: Long)

    private fun extractMetadata(uri: Uri): AudioMetadata {
        val retriever = MediaMetadataRetriever()
        var title = ""
        var artist = ""
        var duration = 0L
        try {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }

        if (title.isBlank()) {
            title = queryDisplayName(uri).substringBeforeLast(".").ifBlank { "Untitled Track" }
        }
        if (artist.isBlank()) {
            artist = "Unknown Artist"
        }
        return AudioMetadata(title.trim(), artist.trim(), duration)
    }

    private fun queryDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx) ?: ""
                }
            }
        return uri.lastPathSegment.orEmpty()
    }
}

private fun generateKaraokeWavInternal(
    originalWav: File,
    karaokeWav: File,
    sampleRate: Int,
    isSourceMono: Boolean,
    suppressionStrength: Float,
    onProgress: (Int) -> Unit
) {
    val totalPcmBytes = max(0L, originalWav.length() - 44L)
    val totalFrames = totalPcmBytes / 4L
    val strength = suppressionStrength.coerceIn(0.4f, 1.0f)

    // Crossover biquad filters for mid channel: preserve sub-bass (<175 Hz) and crisp air (>6800 Hz)
    val lowPass = BiquadFilter.lowPass(sampleRate.toDouble(), 175.0, 0.7071)
    val highPass = BiquadFilter.highPass(sampleRate.toDouble(), 6800.0, 0.7071)
    val vocalNotch = BiquadFilter.bandStop(sampleRate.toDouble(), 1200.0, 0.75)

    DataInputStream(BufferedInputStream(FileInputStream(originalWav), 65536)).use { input ->
        input.skipBytes(44)
        BufferedOutputStream(FileOutputStream(karaokeWav), 65536).use { out ->
            out.write(ByteArray(44))

            val readBuf = ByteArray(16384)
            val writeBuf = ByteArray(16384)
            var processedFrames = 0L
            var lastPct = -1

            while (true) {
                val bytesRead = input.read(readBuf)
                if (bytesRead <= 0) break

                val framesInChunk = bytesRead / 4
                val bb = ByteBuffer.wrap(readBuf, 0, framesInChunk * 4).order(ByteOrder.LITTLE_ENDIAN)
                var outPos = 0

                for (i in 0 until framesInChunk) {
                    val l = bb.short / 32768f
                    val r = bb.short / 32768f

                    val outL: Float
                    val outR: Float

                    if (isSourceMono) {
                        val notched = vocalNotch.process(l.toDouble()).toFloat()
                        val blended = l * (1f - strength) + notched * strength
                        outL = blended
                        outR = blended
                    } else {
                        val mid = (l + r) * 0.5f
                        val side = (l - r) * 0.5f

                        val midLow = lowPass.process(mid.toDouble()).toFloat()
                        val midHigh = highPass.process(mid.toDouble()).toFloat()
                        val vocalBandMid = mid - midLow - midHigh

                        val residualMid = vocalBandMid * (1f - strength)
                        val sideBoost = side * (1.0f + 0.25f * strength)

                        outL = softLimitInternal(sideBoost + midLow + midHigh + residualMid)
                        outR = softLimitInternal(-sideBoost + midLow + midHigh + residualMid)
                    }

                    val pcmL = (outL * 32767f).toInt().coerceIn(-32768, 32767)
                    val pcmR = (outR * 32767f).toInt().coerceIn(-32768, 32767)

                    writeBuf[outPos++] = (pcmL and 0xFF).toByte()
                    writeBuf[outPos++] = ((pcmL ushr 8) and 0xFF).toByte()
                    writeBuf[outPos++] = (pcmR and 0xFF).toByte()
                    writeBuf[outPos++] = ((pcmR ushr 8) and 0xFF).toByte()
                }

                out.write(writeBuf, 0, outPos)
                processedFrames += framesInChunk
                if (totalFrames > 0) {
                    val pct = ((processedFrames * 100L) / totalFrames).toInt().coerceIn(0, 100)
                    if (pct != lastPct) {
                        lastPct = pct
                        onProgress(pct)
                    }
                }
            }
        }
    }

    writeWavHeaderInternal(karaokeWav, totalPcmBytes, sampleRate, 2, 16)
    onProgress(100)
}

private fun softLimitInternal(x: Float): Float {
    return if (abs(x) <= 0.85f) x else tanh(x.toDouble()).toFloat()
}

private fun writeWavHeaderInternal(
    file: File,
    pcmDataBytes: Long,
    sampleRate: Int,
    channels: Int,
    bitsPerSample: Int
) {
    val header = ByteArray(44)
    val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
    val byteRate = sampleRate * channels * bitsPerSample / 8
    val blockAlign = channels * bitsPerSample / 8
    bb.put("RIFF".toByteArray(Charsets.US_ASCII))
    bb.putInt((pcmDataBytes + 36L).toInt())
    bb.put("WAVE".toByteArray(Charsets.US_ASCII))
    bb.put("fmt ".toByteArray(Charsets.US_ASCII))
    bb.putInt(16)
    bb.putShort(1.toShort())
    bb.putShort(channels.toShort())
    bb.putInt(sampleRate)
    bb.putInt(byteRate)
    bb.putShort(blockAlign.toShort())
    bb.putShort(bitsPerSample.toShort())
    bb.put("data".toByteArray(Charsets.US_ASCII))
    bb.putInt(pcmDataBytes.toInt())
    RandomAccessFile(file, "rw").use { raf ->
        raf.seek(0)
        raf.write(header)
    }
}

private class BiquadFilter(
    private val b0: Double,
    private val b1: Double,
    private val b2: Double,
    private val a1: Double,
    private val a2: Double
) {
    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0

    fun process(x: Double): Double {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1
        x1 = x
        y2 = y1
        y1 = y
        return y
    }

    companion object {
        fun lowPass(sampleRate: Double, cutoffHz: Double, q: Double): BiquadFilter {
            val w0 = 2.0 * PI * cutoffHz / sampleRate
            val alpha = sin(w0) / (2.0 * q)
            val cosW0 = cos(w0)
            val a0 = 1.0 + alpha
            return BiquadFilter(
                b0 = ((1.0 - cosW0) / 2.0) / a0,
                b1 = (1.0 - cosW0) / a0,
                b2 = ((1.0 - cosW0) / 2.0) / a0,
                a1 = (-2.0 * cosW0) / a0,
                a2 = (1.0 - alpha) / a0
            )
        }

        fun highPass(sampleRate: Double, cutoffHz: Double, q: Double): BiquadFilter {
            val w0 = 2.0 * PI * cutoffHz / sampleRate
            val alpha = sin(w0) / (2.0 * q)
            val cosW0 = cos(w0)
            val a0 = 1.0 + alpha
            return BiquadFilter(
                b0 = ((1.0 + cosW0) / 2.0) / a0,
                b1 = (-(1.0 + cosW0)) / a0,
                b2 = ((1.0 + cosW0) / 2.0) / a0,
                a1 = (-2.0 * cosW0) / a0,
                a2 = (1.0 - alpha) / a0
            )
        }

        fun bandStop(sampleRate: Double, centerHz: Double, q: Double): BiquadFilter {
            val w0 = 2.0 * PI * centerHz / sampleRate
            val alpha = sin(w0) / (2.0 * q)
            val cosW0 = cos(w0)
            val a0 = 1.0 + alpha
            return BiquadFilter(
                b0 = 1.0 / a0,
                b1 = (-2.0 * cosW0) / a0,
                b2 = 1.0 / a0,
                a1 = (-2.0 * cosW0) / a0,
                a2 = (1.0 - alpha) / a0
            )
        }
    }
}
