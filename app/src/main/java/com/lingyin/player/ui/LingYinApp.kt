package com.lingyin.player.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.lingyin.player.data.db.PlaylistWithCount
import com.lingyin.player.data.db.SongEntity
import com.lingyin.player.ui.components.AddSongsToPlaylistDialog
import com.lingyin.player.ui.components.AddToPlaylistSheet
import com.lingyin.player.ui.components.ImportMusicSheet
import com.lingyin.player.ui.components.MiniPlayerBar
import com.lingyin.player.ui.components.PlaylistNameDialog
import com.lingyin.player.ui.components.QueueBottomSheet
import com.lingyin.player.ui.components.SleepTimerBottomSheet
import com.lingyin.player.ui.screens.LibraryScreen
import com.lingyin.player.ui.screens.NowPlayingScreen
import com.lingyin.player.ui.screens.PlaylistDetailScreen
import com.lingyin.player.ui.screens.PlaylistsScreen
import com.lingyin.player.ui.screens.SkinsScreen
import com.lingyin.player.ui.theme.AppSkin
import com.lingyin.player.ui.theme.LingYinTheme
import com.lingyin.player.ui.theme.LocalSkinVisuals
import java.io.File

private enum class MainTab(val label: String) {
    LIBRARY("曲库"),
    PLAYLISTS("歌单"),
    SKINS("皮肤")
}

private sealed class PlaylistDetailTarget {
    data object Favorites : PlaylistDetailTarget()
    data class Custom(val id: Long, val name: String) : PlaylistDetailTarget()
}

@Composable
fun LingYinApp(
    viewModel: MusicViewModel = viewModel()
) {
    val context = LocalContext.current
    val userPrefs by viewModel.userPrefs.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()
    val filteredSongs by viewModel.filteredSongs.collectAsState()
    val favoriteSongs by viewModel.favoriteSongs.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val playbackState by viewModel.playbackState.collectAsState()
    val currentSong by viewModel.currentSong.collectAsState()
    val queueSongs by viewModel.queueSongs.collectAsState()
    val currentLyrics by viewModel.currentLyrics.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isImporting by viewModel.isImporting.collectAsState()

    val activeSkin = remember(userPrefs.skinId) { AppSkin.fromId(userPrefs.skinId) }
    val customBgFile = remember(userPrefs.customBackgroundPath) {
        userPrefs.customBackgroundPath?.let { File(it) }?.takeIf { it.exists() }
    }
    val hasCustomBg = customBgFile != null

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Navigation & Modal States
    var activeTab by remember { mutableStateOf(MainTab.LIBRARY) }
    var playlistDetailTarget by remember { mutableStateOf<PlaylistDetailTarget?>(null) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showImportSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var songForPlaylistSheet by remember { mutableStateOf<SongEntity?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var playlistToRename by remember { mutableStateOf<PlaylistWithCount?>(null) }
    var showAddSongsDialogForPlaylist by remember { mutableStateOf<PlaylistDetailTarget.Custom?>(null) }
    var songIdPendingLrc by remember { mutableStateOf<Long?>(null) }

    // Activity Result Launchers
    val pickFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importFiles(uris)
    }

    val pickFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.importFolder(treeUri)
    }

    val pickLrcLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetId = songIdPendingLrc
        songIdPendingLrc = null
        if (targetId != null && uri != null) {
            viewModel.attachLyricsToSong(targetId, uri)
        }
    }

    val pickCustomBgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.setCustomBackground(uri)
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.scanDeviceMusic()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    // Ask notification permission once on Android 13+ so media controls appear in notification shade
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val requestScanDevice: () -> Unit = {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        val granted = ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.scanDeviceMusic()
        } else {
            audioPermissionLauncher.launch(perm)
        }
    }

    val requestAttachLyrics: (SongEntity) -> Unit = { song ->
        songIdPendingLrc = song.id
        pickLrcLauncher.launch(arrayOf("*/*"))
    }

    // System Back Handling
    BackHandler(enabled = showNowPlaying || playlistDetailTarget != null) {
        when {
            showNowPlaying -> showNowPlaying = false
            playlistDetailTarget != null -> playlistDetailTarget = null
        }
    }

    LingYinTheme(
        skin = activeSkin,
        hasCustomBackground = hasCustomBg
    ) {
        val visuals = LocalSkinVisuals.current
        val view = LocalView.current
        if (!view.isInEditMode) {
            SideEffect {
                val window = (view.context as? Activity)?.window ?: return@SideEffect
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !visuals.isEffectiveDark
                insetsController.isAppearanceLightNavigationBars = !visuals.isEffectiveDark
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            // Root Skin Layer: Custom Photo Background + Dim Scrim OR Solid Skin Background
            if (customBgFile != null) {
                AsyncImage(
                    model = customBgFile,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = userPrefs.backgroundDimAlpha))
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                )
            }

            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    Column(modifier = Modifier.navigationBarsPadding()) {
                        currentSong?.let { song ->
                            MiniPlayerBar(
                                song = song,
                                isPlaying = playbackState.isPlaying,
                                positionMs = playbackState.positionMs,
                                durationMs = playbackState.durationMs,
                                onExpand = { showNowPlaying = true },
                                onTogglePlayPause = { viewModel.togglePlayPause() },
                                onSkipNext = { viewModel.skipToNext() }
                            )
                        }
                        NavigationBar(
                            containerColor = visuals.navBarColor
                        ) {
                            NavigationBarItem(
                                selected = activeTab == MainTab.LIBRARY,
                                onClick = {
                                    activeTab = MainTab.LIBRARY
                                    playlistDetailTarget = null
                                },
                                icon = { Icon(Icons.Rounded.MusicNote, contentDescription = null) },
                                label = { Text(MainTab.LIBRARY.label) }
                            )
                            NavigationBarItem(
                                selected = activeTab == MainTab.PLAYLISTS,
                                onClick = { activeTab = MainTab.PLAYLISTS },
                                icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
                                label = { Text(MainTab.PLAYLISTS.label) }
                            )
                            NavigationBarItem(
                                selected = activeTab == MainTab.SKINS,
                                onClick = {
                                    activeTab = MainTab.SKINS
                                    playlistDetailTarget = null
                                },
                                icon = { Icon(Icons.Rounded.Palette, contentDescription = null) },
                                label = { Text(MainTab.SKINS.label) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(bottom = innerPadding.calculateBottomPadding())
                ) {
                    when (activeTab) {
                        MainTab.LIBRARY -> {
                            LibraryScreen(
                                songs = filteredSongs,
                                totalSongCount = allSongs.size,
                                searchQuery = searchQuery,
                                sortOrder = userPrefs.sortOrder,
                                currentSongId = playbackState.currentSongId,
                                isPlaying = playbackState.isPlaying,
                                isImporting = isImporting,
                                playbackMode = playbackState.playbackMode,
                                sleepTimerRemainingMs = playbackState.sleepTimerRemainingMs,
                                sleepAtEndOfTrack = playbackState.sleepAtEndOfTrack,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onSelectSortOrder = viewModel::setSortOrder,
                                onOpenImportSheet = { showImportSheet = true },
                                onQuickImportFolder = { pickFolderLauncher.launch(null) },
                                onQuickImportFiles = { pickFilesLauncher.launch(arrayOf("audio/*")) },
                                onQuickScanDevice = requestScanDevice,
                                onOpenSleepTimer = { showSleepTimerSheet = true },
                                onCyclePlaybackMode = viewModel::cyclePlaybackMode,
                                onPlaySong = viewModel::playFromList,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onPlayNext = viewModel::playNext,
                                onAddToPlaylist = { songForPlaylistSheet = it },
                                onAttachLyrics = requestAttachLyrics,
                                onRemoveSong = viewModel::removeSongFromLibrary
                            )
                        }

                        MainTab.PLAYLISTS -> {
                            val detail = playlistDetailTarget
                            if (detail == null) {
                                PlaylistsScreen(
                                    favoriteCount = favoriteSongs.size,
                                    playlists = playlists,
                                    onOpenFavorites = { playlistDetailTarget = PlaylistDetailTarget.Favorites },
                                    onOpenPlaylist = {
                                        playlistDetailTarget = PlaylistDetailTarget.Custom(it.id, it.name)
                                    },
                                    onCreatePlaylist = { showCreatePlaylistDialog = true },
                                    onRenamePlaylist = { playlistToRename = it },
                                    onDeletePlaylist = { viewModel.deletePlaylist(it) }
                                )
                            } else {
                                when (detail) {
                                    is PlaylistDetailTarget.Favorites -> {
                                        PlaylistDetailScreen(
                                            title = "我喜欢的音乐",
                                            isFavorites = true,
                                            songs = favoriteSongs,
                                            currentSongId = playbackState.currentSongId,
                                            isPlaying = playbackState.isPlaying,
                                            onBack = { playlistDetailTarget = null },
                                            onAddSongs = null,
                                            onPlaySong = viewModel::playFromList,
                                            onToggleFavorite = viewModel::toggleFavorite,
                                            onPlayNext = viewModel::playNext,
                                            onAddToOtherPlaylist = { songForPlaylistSheet = it },
                                            onAttachLyrics = requestAttachLyrics,
                                            onRemoveFromThisPlaylist = { viewModel.toggleFavorite(it) }
                                        )
                                    }

                                    is PlaylistDetailTarget.Custom -> {
                                        val latestName = playlists.firstOrNull { it.id == detail.id }?.name ?: detail.name
                                        val playlistSongs by remember(detail.id) {
                                            viewModel.observeSongsInPlaylist(detail.id)
                                        }.collectAsState(initial = emptyList())

                                        PlaylistDetailScreen(
                                            title = latestName,
                                            isFavorites = false,
                                            songs = playlistSongs,
                                            currentSongId = playbackState.currentSongId,
                                            isPlaying = playbackState.isPlaying,
                                            onBack = { playlistDetailTarget = null },
                                            onAddSongs = {
                                                showAddSongsDialogForPlaylist =
                                                    PlaylistDetailTarget.Custom(detail.id, latestName)
                                            },
                                            onPlaySong = viewModel::playFromList,
                                            onToggleFavorite = viewModel::toggleFavorite,
                                            onPlayNext = viewModel::playNext,
                                            onAddToOtherPlaylist = { songForPlaylistSheet = it },
                                            onAttachLyrics = requestAttachLyrics,
                                            onRemoveFromThisPlaylist = {
                                                viewModel.removeSongFromPlaylist(detail.id, it)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        MainTab.SKINS -> {
                            SkinsScreen(
                                selectedSkin = activeSkin,
                                customBackgroundPath = userPrefs.customBackgroundPath,
                                backgroundDimAlpha = userPrefs.backgroundDimAlpha,
                                sleepTimerRemainingMs = playbackState.sleepTimerRemainingMs,
                                sleepAtEndOfTrack = playbackState.sleepAtEndOfTrack,
                                songCount = allSongs.size,
                                favoriteCount = favoriteSongs.size,
                                playlistCount = playlists.size,
                                onSelectSkin = viewModel::selectSkin,
                                onPickCustomBackground = {
                                    pickCustomBgLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onClearCustomBackground = viewModel::clearCustomBackground,
                                onDimAlphaChange = viewModel::setBackgroundDimAlpha,
                                onOpenSleepTimer = { showSleepTimerSheet = true }
                            )
                        }
                    }
                }
            }

            // Full-Screen Now Playing Overlay
            AnimatedVisibility(
                visible = showNowPlaying && currentSong != null,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                currentSong?.let { song ->
                    NowPlayingScreen(
                        song = song,
                        lyrics = currentLyrics,
                        isPlaying = playbackState.isPlaying,
                        positionMs = playbackState.positionMs,
                        durationMs = playbackState.durationMs,
                        playbackMode = playbackState.playbackMode,
                        sleepTimerRemainingMs = playbackState.sleepTimerRemainingMs,
                        sleepAtEndOfTrack = playbackState.sleepAtEndOfTrack,
                        onCollapse = { showNowPlaying = false },
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onSkipPrevious = viewModel::skipToPrevious,
                        onSkipNext = viewModel::skipToNext,
                        onSeekTo = viewModel::seekTo,
                        onCyclePlaybackMode = viewModel::cyclePlaybackMode,
                        onToggleFavorite = { viewModel.toggleFavorite(song) },
                        onOpenQueue = { showQueueSheet = true },
                        onOpenSleepTimer = { showSleepTimerSheet = true },
                        onAddToPlaylist = { songForPlaylistSheet = song },
                        onAttachLyrics = { requestAttachLyrics(song) }
                    )
                }
            }

            // Modal Sheets & Dialogs
            if (showImportSheet) {
                ImportMusicSheet(
                    onDismiss = { showImportSheet = false },
                    onImportFolder = { pickFolderLauncher.launch(null) },
                    onImportFiles = { pickFilesLauncher.launch(arrayOf("audio/*")) },
                    onScanDevice = requestScanDevice
                )
            }

            songForPlaylistSheet?.let { targetSong ->
                AddToPlaylistSheet(
                    song = targetSong,
                    playlists = playlists,
                    onDismiss = { songForPlaylistSheet = null },
                    onSelectPlaylist = { playlist ->
                        viewModel.addSongToPlaylist(playlist.id, playlist.name, targetSong.id)
                    },
                    onRequestCreatePlaylist = { showCreatePlaylistDialog = true }
                )
            }

            if (showCreatePlaylistDialog) {
                PlaylistNameDialog(
                    title = "新建歌单",
                    confirmLabel = "创建",
                    onDismiss = { showCreatePlaylistDialog = false },
                    onConfirm = viewModel::createPlaylist
                )
            }

            playlistToRename?.let { target ->
                PlaylistNameDialog(
                    title = "重命名歌单",
                    initialName = target.name,
                    confirmLabel = "保存",
                    onDismiss = { playlistToRename = null },
                    onConfirm = { newName -> viewModel.renamePlaylist(target.id, newName) }
                )
            }

            showAddSongsDialogForPlaylist?.let { target ->
                val existingSongs by remember(target.id) {
                    viewModel.observeSongsInPlaylist(target.id)
                }.collectAsState(initial = emptyList())
                val existingIds = remember(existingSongs) { existingSongs.map { it.id }.toSet() }
                val availableSongs = remember(allSongs, existingIds) {
                    allSongs.filterNot { it.id in existingIds }
                }
                AddSongsToPlaylistDialog(
                    playlistName = target.name,
                    availableSongs = availableSongs,
                    onDismiss = { showAddSongsDialogForPlaylist = null },
                    onConfirm = { selectedIds ->
                        viewModel.addSongsToPlaylist(target.id, target.name, selectedIds)
                    }
                )
            }

            if (showQueueSheet) {
                QueueBottomSheet(
                    queueSongs = queueSongs,
                    currentIndex = playbackState.currentQueueIndex,
                    onDismiss = { showQueueSheet = false },
                    onJumpToIndex = viewModel::jumpToQueueIndex,
                    onRemoveAtIndex = viewModel::removeFromQueue
                )
            }

            if (showSleepTimerSheet) {
                SleepTimerBottomSheet(
                    remainingMs = playbackState.sleepTimerRemainingMs,
                    sleepAtEndOfTrack = playbackState.sleepAtEndOfTrack,
                    onDismiss = { showSleepTimerSheet = false },
                    onSelectPreset = viewModel::setSleepTimer
                )
            }
        }
    }
}
