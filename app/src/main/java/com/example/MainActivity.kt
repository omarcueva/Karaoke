package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.firebase.configureAppCheck
import com.example.ui.SplitStageViewModel
import com.example.ui.screens.LibraryHomeScreen
import com.example.ui.screens.StudioPlayerScreen
import com.example.ui.theme.SplitStageTheme

private const val ROUTE_LIBRARY = "library"
private const val ROUTE_STUDIO = "studio/{songId}"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check before Compose UI, ViewModels, or any Firebase call
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        setContent {
            SplitStageTheme {
                val navController = rememberNavController()
                val viewModel: SplitStageViewModel = viewModel()

                val songs by viewModel.songs.collectAsStateWithLifecycle()
                val activeSong by viewModel.activeSong.collectAsStateWithLifecycle()
                val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
                val outputDevices by viewModel.outputDevices.collectAsStateWithLifecycle()
                val importProgress by viewModel.importProgress.collectAsStateWithLifecycle()
                val fileValidationState by viewModel.fileValidationState.collectAsStateWithLifecycle()
                val lyricsSyncState by viewModel.lyricsSyncState.collectAsStateWithLifecycle()
                val lyricOffsetMs by viewModel.lyricOffsetMs.collectAsStateWithLifecycle()
                val isRegeneratingKaraoke by viewModel.isRegeneratingKaraoke.collectAsStateWithLifecycle()
                val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_LIBRARY
                ) {
                    composable(ROUTE_LIBRARY) {
                        LibraryHomeScreen(
                            songs = songs,
                            outputDevices = outputDevices,
                            importProgress = importProgress,
                            fileValidationState = fileValidationState,
                            statusMessage = statusMessage,
                            onClearStatusMessage = viewModel::clearStatusMessage,
                            onClearImportError = viewModel::clearImportError,
                            onRefreshDevices = viewModel::refreshAudioDevices,
                            onValidateMp3 = viewModel::validateSelectedMp3,
                            onClearValidation = viewModel::clearFileValidation,
                            onImportMp3 = { uri, language, suppression, autoSync ->
                                viewModel.clearFileValidation()
                                viewModel.importMp3AndCreateKaraoke(
                                    sourceUri = uri,
                                    language = language,
                                    vocalSuppression = suppression,
                                    autoSyncLyrics = autoSync,
                                    onCreated = { songId ->
                                        viewModel.openSong(songId, autoPlay = false)
                                        navController.navigate("studio/$songId")
                                    }
                                )
                            },
                            onOpenSong = { songId ->
                                viewModel.openSong(songId, autoPlay = false)
                                navController.navigate("studio/$songId")
                            },
                            onDeleteSong = viewModel::deleteSong
                        )
                    }

                    composable(
                        route = ROUTE_STUDIO,
                        arguments = listOf(navArgument("songId") { type = NavType.LongType })
                    ) {
                        StudioPlayerScreen(
                            song = activeSong,
                            playbackState = playbackState,
                            outputDevices = outputDevices,
                            lyricsSyncState = lyricsSyncState,
                            lyricOffsetMs = lyricOffsetMs,
                            isRegeneratingKaraoke = isRegeneratingKaraoke,
                            statusMessage = statusMessage,
                            onClearStatusMessage = viewModel::clearStatusMessage,
                            onBack = {
                                viewModel.pausePlayback()
                                navController.popBackStack()
                            },
                            onPlay = viewModel::playPlayback,
                            onPause = viewModel::pausePlayback,
                            onStop = viewModel::stopPlayback,
                            onSeekToMs = viewModel::seekTo,
                            onSelectOriginalDevice = viewModel::setOriginalDevice,
                            onSelectKaraokeDevice = viewModel::setKaraokeDevice,
                            onOriginalVolumeChange = viewModel::setOriginalVolume,
                            onKaraokeVolumeChange = viewModel::setKaraokeVolume,
                            onToggleOriginalMute = viewModel::toggleOriginalMute,
                            onToggleKaraokeMute = viewModel::toggleKaraokeMute,
                            onOriginalDelayChange = viewModel::setOriginalDelayMs,
                            onKaraokeDelayChange = viewModel::setKaraokeDelayMs,
                            onRefreshDevices = viewModel::refreshAudioDevices,
                            onAdjustVocalSuppression = viewModel::adjustVocalSuppression,
                            onExportKaraoke = viewModel::exportActiveKaraoke,
                            onSyncLyrics = viewModel::syncLyricsForActiveSong,
                            onShiftLyricOffset = viewModel::shiftLyricOffset,
                            onResetLyricOffset = viewModel::resetLyricOffset
                        )
                    }
                }
            }
        }
    }
}
