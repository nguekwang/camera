package dev.nguekwang.vnitas.data.settings

import dev.nguekwang.vnitas.core.NotSavedException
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
    /** Folder inside the bucket. Always the whole bucket (owner, 2026-12-31: no folder setting). */
    val prefix: String = "",
    val mediaCacheMb: Int = DEFAULT_MEDIA_CACHE_MB,
    val imageCacheMb: Int = DEFAULT_IMAGE_CACHE_MB,
    val videoSpeed: Float = 1.0f,
    val shuffle: Boolean = false,
    val repeatMode: Int = 0,
    val lastSyncAt: Long = 0,
    val lastSyncError: String = "",
)

/** The cache limits are fixed (owner, 2026-12-31: 10 GB and 1 GB, no setting). */
const val DEFAULT_MEDIA_CACHE_MB = 10240
const val DEFAULT_IMAGE_CACHE_MB = 1024

/** The B2 list is always synced automatically, every hour (owner, 2026-12-31: no setting for it). */
const val SYNC_INTERVAL_HOURS = 1

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object K {
        val API = stringPreferencesKey("api_base_url")
        val BUCKET = stringPreferencesKey("b2_bucket")
        val PREFIX = stringPreferencesKey("b2_prefix")
        val VIDEO_SPEED = floatPreferencesKey("video_speed")
        val SHUFFLE = booleanPreferencesKey("shuffle")
        val REPEAT = intPreferencesKey("repeat_mode")
        val LAST_SYNC = longPreferencesKey("last_sync_at")
        val LAST_SYNC_ERROR = stringPreferencesKey("last_sync_error")
    }

    val flow: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            bucket = p[K.BUCKET] ?: "",
            prefix = "",
            mediaCacheMb = DEFAULT_MEDIA_CACHE_MB,
            imageCacheMb = DEFAULT_IMAGE_CACHE_MB,
            videoSpeed = p[K.VIDEO_SPEED] ?: 1.0f,
            shuffle = p[K.SHUFFLE] ?: false,
            repeatMode = p[K.REPEAT] ?: 0,
            lastSyncAt = p[K.LAST_SYNC] ?: 0,
            lastSyncError = p[K.LAST_SYNC_ERROR] ?: "",
        )
    }

    suspend fun current(): AppSettings = flow.first()

    /** Keeps the bucket's name. Throws [NotSavedException] when the storage fails. */
    suspend fun setBucket(bucket: String) {
        try {
            context.dataStore.edit {
                it[K.BUCKET] = bucket.trim()
                it.remove(K.PREFIX)
                // The server URL of 0.5.0 and earlier is not used any more.
                it.remove(K.API)
            }
        } catch (e: java.io.IOException) {
            throw NotSavedException(e)
        }
    }

    /** Drops a folder set in 0.27.0 or earlier. True when there was one, so the caller can clear what was cached for it. */
    suspend fun dropOldFolder(): Boolean {
        var had = false
        context.dataStore.edit {
            had = !it[K.PREFIX].isNullOrEmpty()
            it.remove(K.PREFIX)
        }
        return had
    }
    suspend fun setVideoSpeed(v: Float) = context.dataStore.edit { it[K.VIDEO_SPEED] = v }
    suspend fun setShuffle(v: Boolean) = context.dataStore.edit { it[K.SHUFFLE] = v }
    suspend fun setRepeatMode(v: Int) = context.dataStore.edit { it[K.REPEAT] = v }
    suspend fun setSyncResult(at: Long, error: String) = context.dataStore.edit {
        if (error.isEmpty()) it[K.LAST_SYNC] = at
        it[K.LAST_SYNC_ERROR] = error
    }
}
