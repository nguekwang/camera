package dev.nguekwang.vnitas.data.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dev.nguekwang.vnitas.core.NotSavedException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * One secret text kept encrypted (AES-256-GCM) with its own key in the Android Keystore. The
 * encrypted text is in this app's private "secrets" preferences (no backups, no device transfer),
 * and the Keystore key cannot be copied off the phone. [alias] and [pref] must never change:
 * a new name would lose what is stored.
 */
class KeystoreText(context: Context, private val alias: String, private val pref: String) {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    @Volatile private var cache: String? = null

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(): SecretKey {
        (keyStore().getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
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

    fun hasStored(): Boolean = prefs.contains(pref)

    /** The stored text, or null when none is stored (or the Keystore key was lost, e.g. a restore to a new phone). */
    @Synchronized
    fun get(): String? {
        cache?.let { return it }
        val stored = prefs.getString(pref, null) ?: return null
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
            val plain = cipher.doFinal(bytes, 12, bytes.size - 12)
            val text = String(plain, Charsets.UTF_8)
            plain.fill(0)
            cache = text
            text
        } catch (e: Exception) {
            null
        }
    }

    /** Keeps [text]. Throws [NotSavedException] when the Keystore or the storage fails. */
    @Synchronized
    fun set(text: String) {
        val saved = try {
            val plain = text.toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val out = cipher.iv + cipher.doFinal(plain)
            plain.fill(0)
            prefs.edit().putString(pref, Base64.encodeToString(out, Base64.NO_WRAP)).commit()
        } catch (e: Exception) {
            throw NotSavedException(e)
        }
        if (!saved) throw NotSavedException()
        cache = text
    }

    /** Deletes the stored text and the Keystore key. */
    @Synchronized
    fun forget() {
        prefs.edit().remove(pref).commit()
        runCatching { keyStore().deleteEntry(alias) }
        cache = null
    }

    private companion object {
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}
