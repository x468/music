package com.lingyin.player.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lingyin.player.data.model.PlaybackMode
import com.lingyin.player.data.model.SortOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "lingyin_prefs")

data class UserPrefs(
    val skinId: String = "MIDNIGHT_DARK",
    val customBackgroundPath: String? = null,
    val backgroundDimAlpha: Float = 0.58f,
    val playbackMode: PlaybackMode = PlaybackMode.REPEAT_ALL,
    val sortOrder: SortOrder = SortOrder.DATE_ADDED,
    val lastSongId: Long = -1L,
    val lastPositionMs: Long = 0L
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val SKIN_ID = stringPreferencesKey("skin_id")
        val CUSTOM_BG_PATH = stringPreferencesKey("custom_bg_path")
        val BG_DIM_ALPHA = floatPreferencesKey("bg_dim_alpha")
        val PLAYBACK_MODE = stringPreferencesKey("playback_mode")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val LAST_SONG_ID = longPreferencesKey("last_song_id")
        val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
    }

    val userPrefs: Flow<UserPrefs> = context.dataStore.data.map { prefs ->
        UserPrefs(
            skinId = prefs[Keys.SKIN_ID] ?: "MIDNIGHT_DARK",
            customBackgroundPath = prefs[Keys.CUSTOM_BG_PATH]?.takeIf { it.isNotBlank() },
            backgroundDimAlpha = (prefs[Keys.BG_DIM_ALPHA] ?: 0.58f).coerceIn(0.20f, 0.88f),
            playbackMode = PlaybackMode.fromName(prefs[Keys.PLAYBACK_MODE]),
            sortOrder = SortOrder.fromName(prefs[Keys.SORT_ORDER]),
            lastSongId = prefs[Keys.LAST_SONG_ID] ?: -1L,
            lastPositionMs = prefs[Keys.LAST_POSITION_MS] ?: 0L
        )
    }

    suspend fun setSkin(skinId: String) {
        context.dataStore.edit { it[Keys.SKIN_ID] = skinId }
    }

    suspend fun setCustomBackgroundPath(path: String?) {
        context.dataStore.edit { prefs ->
            if (path.isNullOrBlank()) {
                prefs.remove(Keys.CUSTOM_BG_PATH)
            } else {
                prefs[Keys.CUSTOM_BG_PATH] = path
            }
        }
    }

    suspend fun setBackgroundDimAlpha(alpha: Float) {
        context.dataStore.edit { it[Keys.BG_DIM_ALPHA] = alpha.coerceIn(0.20f, 0.88f) }
    }

    suspend fun setPlaybackMode(mode: PlaybackMode) {
        context.dataStore.edit { it[Keys.PLAYBACK_MODE] = mode.name }
    }

    suspend fun setSortOrder(order: SortOrder) {
        context.dataStore.edit { it[Keys.SORT_ORDER] = order.name }
    }

    suspend fun saveLastPlayback(songId: Long, positionMs: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_SONG_ID] = songId
            prefs[Keys.LAST_POSITION_MS] = positionMs.coerceAtLeast(0L)
        }
    }
}
