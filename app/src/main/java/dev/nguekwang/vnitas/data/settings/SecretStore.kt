package dev.nguekwang.vnitas.data.settings

import android.content.Context
import dev.nguekwang.vnitas.data.api.ApiJson
import kotlinx.serialization.Serializable
import java.security.KeyStore

/** The two secret parts of the B2 key. Bucket and folder are not secret and live in temperatio. */
@Serializable
data class B2Secret(val keyId: String, val appKey: String)

/**
 * Keeps the B2 key encrypted (AES-256-GCM) with a key that never leaves the
 * Android Keystore. The encrypted text is in this app's private storage,
 * which other apps cannot read and which is excluded from backups and device
 * transfer, and the Keystore key cannot be copied off the phone, so the
 * stored text is useless anywhere else. Nothing secret is shipped in the APK.
 *
 * The Keystore key itself does not ask for a fingerprint, so that automatic
 * sync can run in the background (the owner's choice, 2026-12-30). The app has
 * no screen lock of its own (dropped by the owner, 2026-12-31).
 */
class SecretStore(context: Context) {
    // The name from when the library was its own app (Promus). Kept: a new name would lose the stored key.
    private val box = KeystoreText(context, alias = "promus_b2_key", pref = "b2_key")
    @Volatile private var cache: B2Secret? = null

    init {
        // 0.5.0 and earlier kept a server app token here; the server is gone.
        val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
        if (prefs.contains(OLD_TOKEN)) prefs.edit().remove(OLD_TOKEN).apply()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(OLD_ALIAS) }
    }

    fun hasStored(): Boolean = box.hasStored()

    /** The stored B2 key, or null when none is stored (or the Keystore key was lost, e.g. a restore to a new phone). */
    @Synchronized
    fun get(): B2Secret? {
        cache?.let { return it }
        val json = box.get() ?: return null
        return runCatching { ApiJson.decodeFromString(B2Secret.serializer(), json) }.getOrNull()?.also { cache = it }
    }

    @Synchronized
    fun set(secret: B2Secret) {
        val clean = B2Secret(secret.keyId.trim(), secret.appKey.trim())
        box.set(ApiJson.encodeToString(B2Secret.serializer(), clean))
        cache = clean
    }

    /** Deletes the stored key and the Keystore key. */
    @Synchronized
    fun forget() {
        box.forget()
        cache = null
    }

    private companion object {
        const val OLD_ALIAS = "b2media_app_token"
        const val OLD_TOKEN = "app_token"
    }
}
