package dev.nguekwang.camera.data.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dev.nguekwang.camera.data.api.ApiJson
import kotlinx.serialization.Serializable
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The two secret parts of the B2 key. Bucket and folder are not secret and live in Settings. */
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
 * sync can run in the background (the owner's choice, 2026-12-30). The
 * screens are locked by the biometric check in [dev.nguekwang.camera.ui.lock].
 */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    @Volatile private var cache: B2Secret? = null

    init {
        // 0.5.0 and earlier kept a server app token here; the server is gone.
        if (prefs.contains(OLD_TOKEN)) prefs.edit().remove(OLD_TOKEN).apply()
        runCatching { keyStore().deleteEntry(OLD_ALIAS) }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(): SecretKey {
        (keyStore().getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(spec)
            generateKey()
        }
    }

    fun hasStored(): Boolean = prefs.contains(SECRET)

    /** The stored B2 key, or null when none is stored (or the Keystore key was lost, e.g. a restore to a new phone). */
    @Synchronized
    fun get(): B2Secret? {
        cache?.let { return it }
        val stored = prefs.getString(SECRET, null) ?: return null
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
            val plain = cipher.doFinal(bytes, 12, bytes.size - 12)
            val s = ApiJson.decodeFromString(B2Secret.serializer(), String(plain, Charsets.UTF_8))
            plain.fill(0)
            cache = s
            s
        } catch (e: Exception) {
            null
        }
    }

    @Synchronized
    fun set(secret: B2Secret) {
        val clean = B2Secret(secret.keyId.trim(), secret.appKey.trim())
        val plain = ApiJson.encodeToString(B2Secret.serializer(), clean).toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val out = cipher.iv + cipher.doFinal(plain)
        plain.fill(0)
        prefs.edit().putString(SECRET, Base64.encodeToString(out, Base64.NO_WRAP)).commit()
        cache = clean
    }

    /** Deletes the stored key and the Keystore key. */
    @Synchronized
    fun forget() {
        prefs.edit().remove(SECRET).commit()
        runCatching { keyStore().deleteEntry(ALIAS) }
        cache = null
    }

    private companion object {
        const val TRANSFORM = "AES/GCM/NoPadding"
        // The name from when the library was its own app (Promus). Kept: a new name would lose the stored key.
        const val ALIAS = "promus_b2_key"
        const val SECRET = "b2_key"
        const val OLD_ALIAS = "b2media_app_token"
        const val OLD_TOKEN = "app_token"
    }
}
