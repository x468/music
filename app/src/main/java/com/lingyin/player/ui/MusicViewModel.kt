package com.lingyin.player.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lingyin.player.LingYinApplication
import com.lingyin.player.data.db.PlaylistEntity
import com.lingyin.player.data.db.PlaylistSongCrossRef
import com.lingyin.player.data.db.PlaylistWithCount
import com.lingyin.player.data.db.SongEntity
import com.lingyin.player.data.model.LrcLine
import com.lingyin.player.data.model.SleepTimerPreset
import com.lingyin.player.data.model.SortOrder
import com.lingyin.player.data.prefs.UserPrefs
import com.lingyin.player.lyrics.LrcParser
import com.lingyin.player.player.PlaybackUiState
import com.lingyin.player.ui.theme.AppSkin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class MusicViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LingYinApplication
    private val dao = app.database.musicDao()
    private val preferences = app.preferences
    private val importer = app.importer
    private val playerController = app.playerController

    val userPrefs: StateFlow<UserPrefs> = preferences.userPrefs
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPrefs())

    val allSongs: StateFlow<List<SongEntity>> = dao.observeAllSongs()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val favoriteSongs: StateFlow<List<SongEntity>> = dao.observeFavoriteSongs()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val playlists: StateFlow<List<PlaylistWithCount>> = dao.observePlaylistsWithCount()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val playbackState: StateFlow<PlaybackUiState> = playerController.uiState

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val filteredSongs: StateFlow<List<SongEntity>> = combine(
        allSongs,
        _searchQuery,
        userPrefs.map { it.sortOrder }.distinctUntilChanged()
    ) { songs, query, sortOrder ->
        val trimmed = query.trim()
        val matched = if (trimmed.isEmpty()) {
            songs
        } else {
            songs.filter { song ->
                song.title.contains(trimmed, ignoreCase = true) ||
                    song.artist.contains(trimmed, ignoreCase = true) ||
                    song.album.contains(trimmed, ignoreCase = true)
            }
        }
        when (sortOrder) {
            SortOrder.DATE_ADDED -> matched.sortedByDescending { it.dateAdded }
            SortOrder.TITLE -> matched.sortedBy { it.title.lowercase() }
            SortOrder.ARTIST -> matched.sortedWith(
                compareBy<SongEntity> { it.artist.lowercase() }.thenBy { it.title.lowercase() }
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val currentSong: StateFlow<SongEntity?> = combine(
        allSongs,
        playbackState.map { it.currentSongId }.distinctUntilChanged()
    ) { songs, currentId ->
        if (currentId == null) null else songs.firstOrNull { it.id == currentId }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val queueSongs: StateFlow<List<SongEntity>> = combine(
        allSongs,
        playbackState.map { it.queueSongIds }.distinctUntilChanged()
    ) { songs, ids ->
        val byId = songs.associateBy { it.id }
        ids.mapNotNull { byId[it] }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val currentLyrics: StateFlow<List<LrcLine>> = currentSong
        .map { it?.id to it?.lrcUri }
        .distinctUntilChanged()
        .flatMapLatest { (_, lrcUri) ->
            flow {
                if (lrcUri.isNullOrBlank()) {
                    emit(emptyList())
                } else {
                    emit(LrcParser.parseFromUri(app, lrcUri))
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var hasRestoredSession = false

    init {
        playerController.connect()
        viewModelScope.launch {
            val prefs = preferences.userPrefs.first()
            playerController.setPlaybackMode(prefs.playbackMode)
        }
        viewModelScope.launch {
            combine(
                allSongs,
                playbackState.map { it.isConnected }.distinctUntilChanged()
            ) { songs, connected -> songs to connected }
                .collect { (songs, connected) ->
                    if (!hasRestoredSession && connected && songs.isNotEmpty()) {
                        hasRestoredSession = true
                        if (playerController.uiState.value.queueSongIds.isEmpty()) {
                            val prefs = preferences.userPrefs.first()
                            if (prefs.lastSongId > 0L) {
                                val index = songs.indexOfFirst { it.id == prefs.lastSongId }
                                if (index >= 0) {
                                    playerController.playQueue(
                                        songs = songs,
                                        startIndex = index,
                                        autoPlay = false,
                                        startPositionMs = prefs.lastPositionMs
                                    )
                                }
                            }
                        }
                    }
                }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch {
            preferences.setSortOrder(order)
        }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val res = importer.importFiles(uris)
                val msg = when {
                    res.importedCount > 0 && res.skippedCount > 0 ->
                        "已导入 ${res.importedCount} 首，跳过 ${res.skippedCount} 首重复曲目"
                    res.importedCount > 0 ->
                        "成功导入 ${res.importedCount} 首音乐"
                    else -> "所选歌曲已在曲库中"
                }
                _messages.tryEmit(msg)
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun importFolder(treeUri: Uri?) {
        if (treeUri == null) return
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val res = importer.importFolder(treeUri)
                val msg = buildString {
                    if (res.importedCount > 0) {
                        append("已导入 ${res.importedCount} 首音乐")
                    } else {
                        append("未发现新增音乐")
                    }
                    if (res.lyricsMatchedCount > 0) {
                        append("，匹配 ${res.lyricsMatchedCount} 份歌词")
                    }
                }
                _messages.tryEmit(msg)
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun scanDeviceMusic() {
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val res = importer.scanMediaStore()
                val msg = if (res.importedCount > 0) {
                    "已扫描并导入 ${res.importedCount} 首本机音乐"
                } else {
                    "未发现新的本机音频文件"
                }
                _messages.tryEmit(msg)
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun playFromList(songs: List<SongEntity>, startIndex: Int) {
        if (songs.isEmpty()) return
        playerController.playQueue(songs, startIndex, autoPlay = true)
    }

    fun playNext(song: SongEntity) {
        playerController.playNext(song)
        _messages.tryEmit("已将「${song.title}」设为下一首播放")
    }

    fun togglePlayPause() {
        if (playbackState.value.queueSongIds.isEmpty()) {
            val library = filteredSongs.value.ifEmpty { allSongs.value }
            if (library.isNotEmpty()) {
                playerController.playQueue(library, 0, autoPlay = true)
            }
        } else {
            playerController.togglePlayPause()
        }
    }

    fun skipToNext() = playerController.skipToNext()

    fun skipToPrevious() = playerController.skipToPrevious()

    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs)

    fun jumpToQueueIndex(index: Int) = playerController.jumpToQueueIndex(index)

    fun removeFromQueue(index: Int) = playerController.removeFromQueue(index)

    fun cyclePlaybackMode() {
        val next = playbackState.value.playbackMode.next()
        playerController.setPlaybackMode(next)
        viewModelScope.launch {
            preferences.setPlaybackMode(next)
        }
        _messages.tryEmit("已切换为：${next.label}")
    }

    fun setSleepTimer(preset: SleepTimerPreset) {
        playerController.setSleepTimer(preset)
        val msg = when (preset) {
            SleepTimerPreset.OFF -> "已关闭定时停止"
            SleepTimerPreset.END_OF_TRACK -> "已设为播完当前歌曲后停止"
            else -> "已设置 ${preset.minutes} 分钟后自动停止播放"
        }
        _messages.tryEmit(msg)
    }

    fun toggleFavorite(song: SongEntity) {
        viewModelScope.launch {
            val target = !song.isFavorite
            dao.setFavorite(song.id, target)
            _messages.tryEmit(if (target) "已加入我喜欢的音乐" else "已取消喜欢")
        }
    }

    fun attachLyricsToSong(songId: Long, lrcUri: Uri?) {
        if (lrcUri == null) return
        viewModelScope.launch {
            importer.takePersistableReadPermission(lrcUri)
            dao.updateLrcUri(songId, lrcUri.toString())
            _messages.tryEmit("已绑定本地歌词文件")
        }
    }

    fun removeSongFromLibrary(song: SongEntity) {
        viewModelScope.launch {
            playerController.removeSongByIdIfQueued(song.id)
            dao.deleteSongById(song.id)
            _messages.tryEmit("已从曲库移除「${song.title}」（未删除手机原文件）")
        }
    }

    fun observeSongsInPlaylist(playlistId: Long): Flow<List<SongEntity>> =
        dao.observeSongsInPlaylist(playlistId)

    fun createPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            dao.insertPlaylist(PlaylistEntity(name = trimmed))
            _messages.tryEmit("已创建歌单「$trimmed」")
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            dao.renamePlaylist(playlistId, trimmed)
            _messages.tryEmit("已重命名为「$trimmed」")
        }
    }

    fun deletePlaylist(playlist: PlaylistWithCount) {
        viewModelScope.launch {
            dao.deletePlaylistById(playlist.id)
            _messages.tryEmit("已删除歌单「${playlist.name}」")
        }
    }

    fun addSongToPlaylist(playlistId: Long, playlistName: String, songId: Long) {
        viewModelScope.launch {
            dao.addSongToPlaylist(PlaylistSongCrossRef(playlistId = playlistId, songId = songId))
            _messages.tryEmit("已加入歌单「$playlistName」")
        }
    }

    fun addSongsToPlaylist(playlistId: Long, playlistName: String, songIds: List<Long>) {
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val refs = songIds.mapIndexed { idx, songId ->
                PlaylistSongCrossRef(playlistId = playlistId, songId = songId, addedAt = now + idx)
            }
            dao.addSongsToPlaylist(refs)
            _messages.tryEmit("已添加 ${songIds.size} 首歌曲到「$playlistName」")
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, song: SongEntity) {
        viewModelScope.launch {
            dao.removeSongFromPlaylist(playlistId, song.id)
            _messages.tryEmit("已从歌单移除「${song.title}」")
        }
    }

    fun selectSkin(skin: AppSkin) {
        viewModelScope.launch {
            preferences.setSkin(skin.id)
        }
    }

    fun setCustomBackground(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            val savedPath = importer.saveCustomBackground(uri)
            if (savedPath != null) {
                preferences.setCustomBackgroundPath(savedPath)
                _messages.tryEmit("已应用相册自定义背景")
            } else {
                _messages.tryEmit("背景图片读取失败，请重试")
            }
        }
    }

    fun clearCustomBackground() {
        viewModelScope.launch {
            importer.deleteCustomBackgroundFiles()
            preferences.setCustomBackgroundPath(null)
            _messages.tryEmit("已恢复纯色主题皮肤")
        }
    }

    fun setBackgroundDimAlpha(alpha: Float) {
        viewModelScope.launch {
            preferences.setBackgroundDimAlpha(alpha)
        }
    }
}
