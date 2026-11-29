package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.LyricSyncRepository
import com.example.audio.AudioKaraokeProcessor
import com.example.audio.AudioValidationResult
import com.example.audio.DualAudioEngine
import com.example.audio.DualPlaybackState
import com.example.data.local.SongRepository
import com.example.data.local.SplitStageDatabase
import com.example.model.AudioOutputDevice
import com.example.model.ImportProgress
import com.example.model.LyricsSyncState
import com.example.model.SongProject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SplitStageViewModel(application: Application) : AndroidViewModel(application) {

    private val database = SplitStageDatabase.getInstance(application)
    private val songRepository = SongRepository(database.songDao())
    private val processor = AudioKaraokeProcessor(application)
    private val audioEngine = DualAudioEngine(application)
    private val lyricSyncRepository = LyricSyncRepository()

    val songs: StateFlow<List<SongProject>> = songRepository.songsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _activeSongId = MutableStateFlow<Long?>(null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeSong: StateFlow<SongProject?> = _activeSongId
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else songRepository.observeSong(id)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val playbackState: StateFlow<DualPlaybackState> = audioEngine.playbackState
    val outputDevices: StateFlow<List<AudioOutputDevice>> = audioEngine.outputDevices

    private val _importProgress = MutableStateFlow<ImportProgress>(ImportProgress.Idle)
    val importProgress: StateFlow<ImportProgress> = _importProgress.asStateFlow()

    private val _lyricsSyncState = MutableStateFlow<LyricsSyncState>(LyricsSyncState.Idle)
    val lyricsSyncState: StateFlow<LyricsSyncState> = _lyricsSyncState.asStateFlow()

    private val _lyricOffsetMs = MutableStateFlow(0L)
    val lyricOffsetMs: StateFlow<Long> = _lyricOffsetMs.asStateFlow()

    private val _isRegeneratingKaraoke = MutableStateFlow(false)
    val isRegeneratingKaraoke: StateFlow<Boolean> = _isRegeneratingKaraoke.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _fileValidationState = MutableStateFlow<AudioValidationResult>(AudioValidationResult.Idle)
    val fileValidationState: StateFlow<AudioValidationResult> = _fileValidationState.asStateFlow()

    fun validateSelectedMp3(uri: Uri) {
        viewModelScope.launch {
            _fileValidationState.value = AudioValidationResult.Validating
            _fileValidationState.value = processor.validateAudioFile(uri)
        }
    }

    fun clearFileValidation() {
        _fileValidationState.value = AudioValidationResult.Idle
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun clearImportError() {
        if (_importProgress.value is ImportProgress.Error) {
            _importProgress.value = ImportProgress.Idle
        }
    }

    fun clearLyricsError() {
        if (_lyricsSyncState.value is LyricsSyncState.Error) {
            _lyricsSyncState.value = LyricsSyncState.Idle
        }
    }

    fun openSong(songId: Long, autoPlay: Boolean = false) {
        _activeSongId.value = songId
        _lyricsSyncState.value = LyricsSyncState.Idle
        _lyricOffsetMs.value = 0L
        viewModelScope.launch {
            val song = songRepository.getSong(songId) ?: return@launch
            audioEngine.loadTracks(
                originalWavPath = song.originalWavPath,
                karaokeWavPath = song.karaokeWavPath,
                sampleRate = song.sampleRate,
                durationMs = song.durationMs
            )
            if (autoPlay) {
                audioEngine.play()
            }
        }
    }

    fun importMp3AndCreateKaraoke(
        sourceUri: Uri,
        language: String,
        vocalSuppression: Float,
        autoSyncLyrics: Boolean,
        onCreated: (Long) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                getApplication<Application>().contentResolver.takePersistableUriPermission(
                    sourceUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            try {
                _importProgress.value = ImportProgress.Decoding(0)
                val result = processor.processMp3ToKaraoke(
                    sourceUri = sourceUri,
                    vocalSuppression = vocalSuppression,
                    onDecodeProgress = { pct ->
                        _importProgress.value = ImportProgress.Decoding(pct)
                    },
                    onSeparateProgress = { pct ->
                        _importProgress.value = ImportProgress.SeparatingVocals(pct)
                    }
                )

                val project = SongProject(
                    title = result.title,
                    artist = result.artist,
                    language = language,
                    sourceUri = sourceUri.toString(),
                    originalWavPath = result.originalWavPath,
                    karaokeWavPath = result.karaokeWavPath,
                    durationMs = result.durationMs,
                    sampleRate = result.sampleRate,
                    vocalSuppression = vocalSuppression,
                    waveformBars = result.waveformBars,
                    syncedLyrics = null
                )
                val insertedId = songRepository.saveSong(project)
                val savedProject = project.copy(id = insertedId)

                if (autoSyncLyrics) {
                    _importProgress.value = ImportProgress.SyncingLyrics(language)
                    runCatching {
                        val payload = processor.prepareAiAudioPayload(sourceUri, result.originalWavPath)
                        val synced = lyricSyncRepository.transcribeAndSyncLyrics(
                            audioBytes = payload.bytes,
                            mimeType = payload.mimeType,
                            languageHint = language,
                            titleHint = result.title,
                            artistHint = result.artist,
                            durationMs = result.durationMs
                        )
                        songRepository.updateLyrics(
                            songId = insertedId,
                            lyrics = synced,
                            language = synced.language.ifBlank { language },
                            title = synced.detectedTitle.ifBlank { savedProject.title },
                            artist = synced.detectedArtist.ifBlank { savedProject.artist }
                        )
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        _statusMessage.value =
                            "Karaoke created, but lyric sync failed: ${err.localizedMessage ?: "Try re-syncing in Studio."}"
                    }
                }

                _importProgress.value = ImportProgress.Idle
                onCreated(insertedId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _importProgress.value = ImportProgress.Error(
                    e.localizedMessage ?: "Unable to decode and process this MP3 file."
                )
            }
        }
    }

    fun syncLyricsForActiveSong(language: String, customLyrics: String?) {
        val song = activeSong.value ?: return
        viewModelScope.launch {
            _lyricsSyncState.value = LyricsSyncState.Syncing(language)
            try {
                val payload = processor.prepareAiAudioPayload(
                    sourceUri = Uri.parse(song.sourceUri),
                    originalWavPath = song.originalWavPath
                )
                val synced = lyricSyncRepository.transcribeAndSyncLyrics(
                    audioBytes = payload.bytes,
                    mimeType = payload.mimeType,
                    languageHint = language,
                    titleHint = song.title,
                    artistHint = song.artist,
                    durationMs = song.durationMs,
                    customLyricsText = customLyrics?.takeIf { it.isNotBlank() }
                )
                songRepository.updateLyrics(
                    songId = song.id,
                    lyrics = synced,
                    language = language,
                    title = synced.detectedTitle.ifBlank { song.title },
                    artist = synced.detectedArtist.ifBlank { song.artist }
                )
                _lyricsSyncState.value = LyricsSyncState.Success(synced)
                _statusMessage.value = "Lyrics synced (${synced.lines.size} lines in $language)"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _lyricsSyncState.value = LyricsSyncState.Error(
                    e.localizedMessage ?: "Failed to transcribe or sync lyrics."
                )
            }
        }
    }

    fun adjustVocalSuppression(newStrength: Float) {
        val song = activeSong.value ?: return
        if (_isRegeneratingKaraoke.value) return
        viewModelScope.launch {
            val wasPlaying = playbackState.value.isPlaying
            val resumePos = playbackState.value.positionMs
            audioEngine.pause()
            _isRegeneratingKaraoke.value = true
            try {
                processor.regenerateKaraokeWithStrength(
                    originalWavPath = song.originalWavPath,
                    karaokeWavPath = song.karaokeWavPath,
                    sampleRate = song.sampleRate,
                    suppressionStrength = newStrength,
                    onProgress = {}
                )
                songRepository.updateVocalSuppression(song.id, newStrength)
                audioEngine.loadTracks(
                    originalWavPath = song.originalWavPath,
                    karaokeWavPath = song.karaokeWavPath,
                    sampleRate = song.sampleRate,
                    durationMs = song.durationMs
                )
                audioEngine.seekTo(resumePos)
                if (wasPlaying) audioEngine.play()
                _statusMessage.value = "Karaoke vocal suppression updated to ${(newStrength * 100).toInt()}%"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Failed to re-process karaoke track."
            } finally {
                _isRegeneratingKaraoke.value = false
            }
        }
    }

    fun exportActiveKaraoke(destinationUri: Uri) {
        val song = activeSong.value ?: return
        viewModelScope.launch {
            try {
                processor.exportKaraokeWav(song.karaokeWavPath, destinationUri)
                _statusMessage.value = "Exported karaoke WAV for \"${song.title}\""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = e.localizedMessage ?: "Export failed."
            }
        }
    }

    fun deleteSong(song: SongProject) {
        viewModelScope.launch {
            if (_activeSongId.value == song.id) {
                audioEngine.stop()
                _activeSongId.value = null
            }
            songRepository.deleteSong(song)
        }
    }

    fun refreshAudioDevices() = audioEngine.refreshDevices()
    fun togglePlayPause() = audioEngine.togglePlayPause()
    fun playPlayback() = audioEngine.play()
    fun pausePlayback() = audioEngine.pause()
    fun stopPlayback() = audioEngine.stop()
    fun seekTo(ms: Long) = audioEngine.seekTo(ms)
    fun setOriginalDevice(id: Int) = audioEngine.setOriginalDevice(id)
    fun setKaraokeDevice(id: Int) = audioEngine.setKaraokeDevice(id)
    fun setOriginalVolume(v: Float) = audioEngine.setOriginalVolume(v)
    fun setKaraokeVolume(v: Float) = audioEngine.setKaraokeVolume(v)
    fun toggleOriginalMute() = audioEngine.toggleOriginalMute()
    fun toggleKaraokeMute() = audioEngine.toggleKaraokeMute()
    fun setOriginalDelayMs(ms: Int) = audioEngine.setOriginalDelayMs(ms)
    fun setKaraokeDelayMs(ms: Int) = audioEngine.setKaraokeDelayMs(ms)

    fun shiftLyricOffset(deltaMs: Long) {
        _lyricOffsetMs.value = (_lyricOffsetMs.value + deltaMs).coerceIn(-4000L, 4000L)
    }

    fun resetLyricOffset() {
        _lyricOffsetMs.value = 0L
    }

    override fun onCleared() {
        super.onCleared()
        audioEngine.release()
    }
}
