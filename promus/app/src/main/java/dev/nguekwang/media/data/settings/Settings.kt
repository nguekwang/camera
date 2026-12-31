package dev.nguekwang.media.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class AppSettings(
    /** B2 bucket name. The key itself is in SecretStore. */
    val bucket: String = "",
    /** Optional folder inside the bucket ("" or "a/b/"). */
    val prefix: String = "",
    val mediaCacheMb: Int = 2048,
    val imageCacheMb: Int = 512,
    val autoSync: Boolean = true,
    val syncIntervalHours: Int = 6,
    val videoSpeed: Float = 1.0f,
    val shuffle: Boolean = false,
    val repeatMode: Int = 0,
    val savePosition: Boolean = true,
    /** Music plays only through Bluetooth audio. On by default; only the user can turn it off. */
    val bluetoothRequired: Boolean = true,
    val lastSyncAt: Long = 0,
    val lastSyncError: String = "",
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object K {
        val API = stringPreferencesKey("api_base_url")
        val BUCKET = stringPreferencesKey("b2_bucket")
        val PREFIX = stringPreferencesKey("b2_prefix")
        val MEDIA_CACHE = intPreferencesKey("media_cache_mb")
        val IMAGE_CACHE = intPreferencesKey("image_cache_mb")
        val AUTO_SYNC = booleanPreferencesKey("auto_sync")
        val SYNC_HOURS = intPreferencesKey("sync_interval_hours")
        val VIDEO_SPEED = floatPreferencesKey("video_speed")
        val SHUFFLE = booleanPreferencesKey("shuffle")
        val REPEAT = intPreferencesKey("repeat_mode")
        val SAVE_POS = booleanPreferencesKey("save_position")
        val BT_REQUIRED = booleanPreferencesKey("bluetooth_required")
        val LAST_SYNC = longPreferencesKey("last_sync_at")
        val LAST_SYNC_ERROR = stringPreferencesKey("last_sync_error")
    }

    val flow: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            bucket = p[K.BUCKET] ?: "",
            prefix = p[K.PREFIX] ?: "",
            mediaCacheMb = p[K.MEDIA_CACHE] ?: 2048,
            imageCacheMb = p[K.IMAGE_CACHE] ?: 512,
            autoSync = p[K.AUTO_SYNC] ?: true,
            syncIntervalHours = p[K.SYNC_HOURS] ?: 6,
            videoSpeed = p[K.VIDEO_SPEED] ?: 1.0f,
            shuffle = p[K.SHUFFLE] ?: false,
            repeatMode = p[K.REPEAT] ?: 0,
            savePosition = p[K.SAVE_POS] ?: true,
            bluetoothRequired = p[K.BT_REQUIRED] ?: true,
            lastSyncAt = p[K.LAST_SYNC] ?: 0,
            lastSyncError = p[K.LAST_SYNC_ERROR] ?: "",
        )
    }

    suspend fun current(): AppSettings = flow.first()

    suspend fun setBucket(bucket: String, prefix: String) = context.dataStore.edit {
        it[K.BUCKET] = bucket.trim()
        it[K.PREFIX] = prefix
        // The server URL of 0.5.0 and earlier is not used any more.
        it.remove(K.API)
    }
    suspend fun setMediaCacheMb(v: Int) = context.dataStore.edit { it[K.MEDIA_CACHE] = v }
    suspend fun setImageCacheMb(v: Int) = context.dataStore.edit { it[K.IMAGE_CACHE] = v }
    suspend fun setAutoSync(v: Boolean) = context.dataStore.edit { it[K.AUTO_SYNC] = v }
    suspend fun setSyncIntervalHours(v: Int) = context.dataStore.edit { it[K.SYNC_HOURS] = v }
    suspend fun setVideoSpeed(v: Float) = context.dataStore.edit { it[K.VIDEO_SPEED] = v }
    suspend fun setShuffle(v: Boolean) = context.dataStore.edit { it[K.SHUFFLE] = v }
    suspend fun setRepeatMode(v: Int) = context.dataStore.edit { it[K.REPEAT] = v }
    suspend fun setSavePosition(v: Boolean) = context.dataStore.edit { it[K.SAVE_POS] = v }
    suspend fun setBluetoothRequired(v: Boolean) = context.dataStore.edit { it[K.BT_REQUIRED] = v }
    suspend fun setSyncResult(at: Long, error: String) = context.dataStore.edit {
        if (error.isEmpty()) it[K.LAST_SYNC] = at
        it[K.LAST_SYNC_ERROR] = error
    }
}
