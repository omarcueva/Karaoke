package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.example.model.AudioOutputDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.max
import kotlin.math.min

enum class PlaybackStatus {
    STOPPED,
    PLAYING,
    PAUSED
}

data class DualPlaybackState(
    val isPlaying: Boolean = false,
    val status: PlaybackStatus = PlaybackStatus.STOPPED,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val originalVolume: Float = 0.85f,
    val karaokeVolume: Float = 1.0f,
    val originalMuted: Boolean = false,
    val karaokeMuted: Boolean = false,
    val originalDelayMs: Int = 0,
    val karaokeDelayMs: Int = 0,
    val selectedOriginalDeviceId: Int? = null,
    val selectedKaraokeDeviceId: Int? = null,
    val actualOriginalRoute: String = "System Default",
    val actualKaraokeRoute: String = "System Default"
)

class DualAudioEngine(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _outputDevices = MutableStateFlow<List<AudioOutputDevice>>(emptyList())
    val outputDevices: StateFlow<List<AudioOutputDevice>> = _outputDevices.asStateFlow()

    private val _playbackState = MutableStateFlow(DualPlaybackState())
    val playbackState: StateFlow<DualPlaybackState> = _playbackState.asStateFlow()

    private var rawDeviceMap: Map<Int, AudioDeviceInfo> = emptyMap()

    private var originalTrack: AudioTrack? = null
    private var karaokeTrack: AudioTrack? = null
    private var originalFilePath: String? = null
    private var karaokeFilePath: String? = null
    private var currentSampleRate: Int = 44100
    private var totalPcmBytes: Long = 0L

    @Volatile
    private var currentFrameCursor: Long = 0L

    @Volatile
    private var seekRequestedFrame: Long = -1L

    private var playbackJob: Job? = null

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }
    }

    init {
        refreshDevices()
        audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
    }

    fun refreshDevices() {
        val rawDevices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { isUserSelectableOutput(it.type) }
            .distinctBy { it.id }

        rawDeviceMap = rawDevices.associateBy { it.id }
        val mapped = rawDevices.map { info -> info.toOutputDevice() }
            .sortedWith(compareByDescending<AudioOutputDevice> { it.isBluetooth }
                .thenByDescending { it.isWired }
                .thenByDescending { it.isSpeaker }
                .thenBy { it.name })

        _outputDevices.value = mapped

        // Auto-assign sensible split defaults when first loading:
        // e.g., Karaoke -> Bluetooth/Wired if present, Original -> Built-in Speaker (or vice versa)
        val cur = _playbackState.value
        val validOrig = cur.selectedOriginalDeviceId?.takeIf { rawDeviceMap.containsKey(it) }
        val validKara = cur.selectedKaraokeDeviceId?.takeIf { rawDeviceMap.containsKey(it) }

        val speaker = mapped.firstOrNull { it.isSpeaker }
        val external = mapped.firstOrNull { it.isBluetooth || it.isWired }

        val nextOrig = validOrig ?: speaker?.id ?: mapped.firstOrNull()?.id
        val nextKara = validKara ?: external?.id ?: speaker?.id ?: mapped.firstOrNull()?.id

        if (nextOrig != cur.selectedOriginalDeviceId || nextKara != cur.selectedKaraokeDeviceId) {
            _playbackState.value = cur.copy(
                selectedOriginalDeviceId = nextOrig,
                selectedKaraokeDeviceId = nextKara
            )
            applyPreferredDevices()
        }
    }

    fun loadTracks(originalWavPath: String, karaokeWavPath: String, sampleRate: Int, durationMs: Long) {
        stop()
        originalFilePath = originalWavPath
        karaokeFilePath = karaokeWavPath
        currentSampleRate = sampleRate.coerceAtLeast(8000)

        val origLen = max(0L, File(originalWavPath).length() - 44L)
        val karaLen = max(0L, File(karaokeWavPath).length() - 44L)
        totalPcmBytes = min(origLen, karaLen)
        currentFrameCursor = 0L

        val computedDuration = if (currentSampleRate > 0) {
            (totalPcmBytes / 4L * 1000L) / currentSampleRate
        } else {
            durationMs
        }

        _playbackState.value = _playbackState.value.copy(
            isPlaying = false,
            status = PlaybackStatus.STOPPED,
            positionMs = 0L,
            durationMs = max(durationMs, computedDuration)
        )
        refreshDevices()
    }

    fun togglePlayPause() {
        if (_playbackState.value.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    fun play() {
        val origPath = originalFilePath ?: return
        val karaPath = karaokeFilePath ?: return
        if (_playbackState.value.isPlaying) return
        if (!File(origPath).exists() || !File(karaPath).exists()) return

        if (currentFrameCursor >= totalPcmBytes / 4L) {
            currentFrameCursor = 0L
        }

        _playbackState.value = _playbackState.value.copy(
            isPlaying = true,
            status = PlaybackStatus.PLAYING
        )
        startDualPlaybackLoop(origPath, karaPath)
    }

    fun pause() {
        val nextStatus = if (_playbackState.value.positionMs > 0L) {
            PlaybackStatus.PAUSED
        } else {
            PlaybackStatus.STOPPED
        }
        _playbackState.value = _playbackState.value.copy(
            isPlaying = false,
            status = nextStatus
        )
        playbackJob?.cancel()
        playbackJob = null
        releaseTracks()
    }

    fun stop() {
        playbackJob?.cancel()
        playbackJob = null
        releaseTracks()
        currentFrameCursor = 0L
        _playbackState.value = _playbackState.value.copy(
            positionMs = 0L,
            isPlaying = false,
            status = PlaybackStatus.STOPPED
        )
    }

    fun seekTo(positionMs: Long) {
        val clampedMs = positionMs.coerceIn(0L, _playbackState.value.durationMs.coerceAtLeast(0L))
        val targetFrame = (clampedMs * currentSampleRate) / 1000L
        currentFrameCursor = targetFrame
        seekRequestedFrame = targetFrame
        _playbackState.value = _playbackState.value.copy(positionMs = clampedMs)
    }

    fun setOriginalDevice(deviceId: Int) {
        _playbackState.value = _playbackState.value.copy(selectedOriginalDeviceId = deviceId)
        applyPreferredDevices()
    }

    fun setKaraokeDevice(deviceId: Int) {
        _playbackState.value = _playbackState.value.copy(selectedKaraokeDeviceId = deviceId)
        applyPreferredDevices()
    }

    fun setOriginalVolume(volume: Float) {
        val v = volume.coerceIn(0f, 1f)
        _playbackState.value = _playbackState.value.copy(originalVolume = v)
        val eff = if (_playbackState.value.originalMuted) 0f else v
        originalTrack?.setVolume(eff)
    }

    fun setKaraokeVolume(volume: Float) {
        val v = volume.coerceIn(0f, 1f)
        _playbackState.value = _playbackState.value.copy(karaokeVolume = v)
        val eff = if (_playbackState.value.karaokeMuted) 0f else v
        karaokeTrack?.setVolume(eff)
    }

    fun toggleOriginalMute() {
        val next = !_playbackState.value.originalMuted
        _playbackState.value = _playbackState.value.copy(originalMuted = next)
        val eff = if (next) 0f else _playbackState.value.originalVolume
        originalTrack?.setVolume(eff)
    }

    fun toggleKaraokeMute() {
        val next = !_playbackState.value.karaokeMuted
        _playbackState.value = _playbackState.value.copy(karaokeMuted = next)
        val eff = if (next) 0f else _playbackState.value.karaokeVolume
        karaokeTrack?.setVolume(eff)
    }

    fun setOriginalDelayMs(delayMs: Int) {
        _playbackState.value = _playbackState.value.copy(originalDelayMs = delayMs.coerceIn(-500, 500))
    }

    fun setKaraokeDelayMs(delayMs: Int) {
        _playbackState.value = _playbackState.value.copy(karaokeDelayMs = delayMs.coerceIn(-500, 500))
    }

    private fun applyPreferredDevices() {
        val state = _playbackState.value
        val origDevice = state.selectedOriginalDeviceId?.let { rawDeviceMap[it] }
        val karaDevice = state.selectedKaraokeDeviceId?.let { rawDeviceMap[it] }

        originalTrack?.let { track ->
            if (origDevice != null) {
                track.preferredDevice = origDevice
            }
            updateActualRouteLabel(isOriginal = true, info = track.routedDevice ?: origDevice)
        } ?: run {
            updateActualRouteLabel(isOriginal = true, info = origDevice)
        }

        karaokeTrack?.let { track ->
            if (karaDevice != null) {
                track.preferredDevice = karaDevice
            }
            updateActualRouteLabel(isOriginal = false, info = track.routedDevice ?: karaDevice)
        } ?: run {
            updateActualRouteLabel(isOriginal = false, info = karaDevice)
        }
    }

    private fun startDualPlaybackLoop(origPath: String, karaPath: String) {
        playbackJob?.cancel()
        playbackJob = scope.launch {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)

            val minBufBytes = AudioTrack.getMinBufferSize(
                currentSampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(8192)
            val bufferSize = max(minBufBytes * 2, 16384)

            val trackOrig = buildAudioTrack(bufferSize)
            val trackKara = buildAudioTrack(bufferSize)

            originalTrack = trackOrig
            karaokeTrack = trackKara

            val state = _playbackState.value
            state.selectedOriginalDeviceId?.let { rawDeviceMap[it] }?.let { trackOrig.preferredDevice = it }
            state.selectedKaraokeDeviceId?.let { rawDeviceMap[it] }?.let { trackKara.preferredDevice = it }

            trackOrig.addOnRoutingChangedListener(
                AudioRouting.OnRoutingChangedListener { router ->
                    updateActualRouteLabel(isOriginal = true, info = router?.routedDevice)
                },
                mainHandler
            )
            trackKara.addOnRoutingChangedListener(
                AudioRouting.OnRoutingChangedListener { router ->
                    updateActualRouteLabel(isOriginal = false, info = router?.routedDevice)
                },
                mainHandler
            )

            trackOrig.setVolume(if (state.originalMuted) 0f else state.originalVolume)
            trackKara.setVolume(if (state.karaokeMuted) 0f else state.karaokeVolume)

            val chunkFrames = 1024 // ~23ms at 44.1kHz for tight sync & 43Hz lyric updates
            val chunkBytes = chunkFrames * 4
            val origBuf = ByteArray(chunkBytes)
            val karaBuf = ByteArray(chunkBytes)

            val totalFrames = totalPcmBytes / 4L
            var origRaf: RandomAccessFile? = null
            var karaRaf: RandomAccessFile? = null

            try {
                origRaf = RandomAccessFile(origPath, "r")
                karaRaf = RandomAccessFile(karaPath, "r")

                trackOrig.play()
                trackKara.play()

                updateActualRouteLabel(isOriginal = true, info = trackOrig.routedDevice)
                updateActualRouteLabel(isOriginal = false, info = trackKara.routedDevice)

                while (isActive && _playbackState.value.isPlaying) {
                    val pendingSeek = seekRequestedFrame
                    if (pendingSeek >= 0L) {
                        currentFrameCursor = pendingSeek.coerceIn(0L, totalFrames)
                        seekRequestedFrame = -1L
                        trackOrig.pause()
                        trackOrig.flush()
                        trackKara.pause()
                        trackKara.flush()
                        trackOrig.play()
                        trackKara.play()
                    }

                    if (currentFrameCursor >= totalFrames) {
                        currentFrameCursor = 0L
                        _playbackState.value = _playbackState.value.copy(
                            isPlaying = false,
                            status = PlaybackStatus.STOPPED,
                            positionMs = 0L
                        )
                        break
                    }

                    val st = _playbackState.value
                    val origOffsetFrames = (st.originalDelayMs.toLong() * currentSampleRate) / 1000L
                    val karaOffsetFrames = (st.karaokeDelayMs.toLong() * currentSampleRate) / 1000L

                    val origReadCount = readAlignedChunk(
                        raf = origRaf,
                        targetFrame = currentFrameCursor - origOffsetFrames,
                        totalFrames = totalFrames,
                        outBuf = origBuf,
                        chunkBytes = chunkBytes
                    )
                    val karaReadCount = readAlignedChunk(
                        raf = karaRaf,
                        targetFrame = currentFrameCursor - karaOffsetFrames,
                        totalFrames = totalFrames,
                        outBuf = karaBuf,
                        chunkBytes = chunkBytes
                    )

                    val framesWritten = max(origReadCount, karaReadCount) / 4
                    if (framesWritten <= 0) {
                        delay(10)
                        continue
                    }

                    // Write concurrently-aligned chunks to both AudioTracks
                    val bytesToWrite = framesWritten * 4
                    trackOrig.write(origBuf, 0, bytesToWrite, AudioTrack.WRITE_BLOCKING)
                    trackKara.write(karaBuf, 0, bytesToWrite, AudioTrack.WRITE_BLOCKING)

                    currentFrameCursor += framesWritten
                    val posMs = (currentFrameCursor * 1000L) / currentSampleRate
                    _playbackState.value = _playbackState.value.copy(positionMs = posMs)
                }
            } catch (_: Exception) {
                // Normal cancellation or device teardown
            } finally {
                runCatching { origRaf?.close() }
                runCatching { karaRaf?.close() }
                releaseTracks()
            }
        }
    }

    private fun readAlignedChunk(
        raf: RandomAccessFile,
        targetFrame: Long,
        totalFrames: Long,
        outBuf: ByteArray,
        chunkBytes: Int
    ): Int {
        outBuf.fill(0)
        if (targetFrame >= totalFrames) return chunkBytes
        if (targetFrame + (chunkBytes / 4) <= 0L) return chunkBytes

        val startFrame = max(0L, targetFrame)
        val leadingSilenceFrames = if (targetFrame < 0L) (-targetFrame).toInt() else 0
        val leadingSilenceBytes = (leadingSilenceFrames * 4).coerceAtMost(chunkBytes)
        val bytesAvailableToRead = chunkBytes - leadingSilenceBytes
        if (bytesAvailableToRead <= 0) return chunkBytes

        val byteOffset = 44L + startFrame * 4L
        val remainingInFile = max(0L, (totalFrames - startFrame) * 4L)
        val toRead = min(bytesAvailableToRead.toLong(), remainingInFile).toInt()
        if (toRead > 0) {
            raf.seek(byteOffset)
            var totalRead = 0
            while (totalRead < toRead) {
                val n = raf.read(outBuf, leadingSilenceBytes + totalRead, toRead - totalRead)
                if (n <= 0) break
                totalRead += n
            }
        }
        return chunkBytes
    }

    private fun buildAudioTrack(bufferSize: Int): AudioTrack {
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(currentSampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun releaseTracks() {
        val t1 = originalTrack
        val t2 = karaokeTrack
        originalTrack = null
        karaokeTrack = null
        runCatching {
            t1?.pause()
            t1?.flush()
            t1?.release()
        }
        runCatching {
            t2?.pause()
            t2?.flush()
            t2?.release()
        }
    }

    private fun updateActualRouteLabel(isOriginal: Boolean, info: AudioDeviceInfo?) {
        val label = info?.let { "${it.toReadableName()} (${it.typeLabel()})" } ?: "System Default"
        _playbackState.value = if (isOriginal) {
            _playbackState.value.copy(actualOriginalRoute = label)
        } else {
            _playbackState.value.copy(actualKaraokeRoute = label)
        }
    }

    fun release() {
        stop()
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
    }

    private fun isUserSelectableOutput(type: Int): Boolean {
        return when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_HEARING_AID -> true
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        type == AudioDeviceInfo.TYPE_HDMI_EARC
                } else {
                    false
                }
            }
        }
    }

    private fun AudioDeviceInfo.toOutputDevice(): AudioOutputDevice {
        val isBt = type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        val isWired = type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_DEVICE
        val isSpk = type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER

        return AudioOutputDevice(
            id = id,
            name = toReadableName(),
            typeLabel = typeLabel(),
            deviceType = type,
            isBluetooth = isBt,
            isWired = isWired,
            isSpeaker = isSpk
        )
    }

    private fun AudioDeviceInfo.toReadableName(): String {
        val raw = productName?.toString()?.trim().orEmpty()
        return when {
            type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Speaker"
            type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Phone Earpiece"
            raw.isNotBlank() && !raw.equals("android", ignoreCase = true) -> raw
            else -> typeLabel()
        }
    }

    private fun AudioDeviceInfo.typeLabel(): String {
        return when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Headphones"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth Audio"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Call"
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Audio"
            AudioDeviceInfo.TYPE_HDMI -> "HDMI"
            AudioDeviceInfo.TYPE_HEARING_AID -> "Hearing Aid"
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
                ) {
                    "LE Audio"
                } else {
                    "Audio Output"
                }
            }
        }
    }
}
