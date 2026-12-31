package dev.nguekwang.camera.data.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the GitHub token the same way [SecretStore] keeps the B2 key: AES-256-GCM with its own key
 * in the Android Keystore, the encrypted text in this app's private storage (no backups, no device
 * transfer). The token is never shown again after it is saved.
 */
class GitHubTokenStore(context: Context) {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    @Volatile private var cache: String? = null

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

    @Synchronized
    fun get(): String? {
        cache?.let { return it }
        val stored = prefs.getString(SECRET, null) ?: return null
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
            val t = String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
            cache = t
            t
        } catch (e: Exception) {
            null
        }
    }

    @Synchronized
    fun set(token: String) {
        val clean = token.trim()
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val out = cipher.iv + cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(SECRET, Base64.encodeToString(out, Base64.NO_WRAP)).commit()
        cache = clean
    }

    @Synchronized
    fun forget() {
        prefs.edit().remove(SECRET).commit()
        runCatching { keyStore().deleteEntry(ALIAS) }
        cache = null
    }

    private companion object {
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val ALIAS = "fons_github_token"
        const val SECRET = "github_token"
    }
}
