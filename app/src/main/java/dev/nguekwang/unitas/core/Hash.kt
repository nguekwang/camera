package dev.nguekwang.unitas.core

import java.security.MessageDigest

object Hash {
    /** SHA-1 of [parts] fed in order, as lowercase hex. */
    fun sha1Hex(vararg parts: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-1")
        parts.forEach(md::update)
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha1Hex(text: String): String = sha1Hex(text.toByteArray())
}
