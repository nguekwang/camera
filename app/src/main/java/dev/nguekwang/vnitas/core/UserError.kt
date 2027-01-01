package dev.nguekwang.vnitas.core

import androidx.media3.common.PlaybackException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** An error the user can understand. [message] is shown as is. */
open class UserError(message: String, cause: Throwable? = null) : Exception(message, cause)

/** A B2 failure or a refused request, with a message the user can read. */
class ApiException(val status: Int, val code: String, message: String) : IOException(message)

/** A key, token or setting that could not be kept on this device (the Android Keystore or the storage failed). */
class NotSavedException(cause: Throwable? = null) : UserError("Could not save on this device. Retry", cause)

/** A call to [service] ("B2" or "GitHub") that never got an answer: no network, refused, timed out, broken off. */
class NoConnectionException(service: String, cause: Throwable) : IOException("Cannot connect to $service. Check the network", cause)

/** Thrown when the app has not been set up yet. */
class NotConfiguredException : IOException("The B2 key and bucket are not set. Enter them in temperatio")

object ErrorText {
    fun of(t: Throwable): String = when (t) {
        is UserError -> t.message ?: "An error occurred"
        is NotConfiguredException, is NoConnectionException -> t.message!!
        is ApiException -> when (t.status) {
            401 -> t.message ?: "The B2 key is not valid. Check it in temperatio"
            403 -> t.message ?: "Access denied"
            404 -> "File not found. It may have been deleted"
            409 -> t.message ?: "A file with the same name already exists"
            413 -> t.message ?: "The file is too large"
            429 -> t.message ?: "Too many requests. Wait a while and retry"
            502, 503, 504 -> t.message ?: problem("B2", "${t.status}")
            507 -> "B2 storage limit reached"
            400 -> t.message ?: "Invalid request"
            411 -> t.message ?: "File size is unknown"
            else -> "B2 error (${t.status}): ${t.message}"
        }
        is StorageFullException -> "Not enough free space on the device (${Format.size(t.needed)} needed)"
        is UnknownHostException, is ConnectException, is SocketTimeoutException, is SSLException ->
            NoConnectionException("B2", t).message!!
        is IOException -> "Network error: ${t.message ?: t.javaClass.simpleName}"
        else -> "Unexpected error (${t.message ?: t.javaClass.simpleName})"
    }

    /** [service] answered, but not with what was asked for; only waiting helps. [code] says what it was. */
    fun problem(service: String, code: String): String = "$service had a problem. Retry later ($code)"

    /**
     * A failed sync of the B2 list in two short lines: what went wrong, then what to do
     * (owner, 2026-12-31). Stored as is and shown in the temperatio tab.
     */
    fun sync(t: Throwable): String {
        val (cause, next) = when (t) {
            is NotConfiguredException -> "B2 key not set" to "Enter it below"
            is ApiException -> when (t.status) {
                401 -> "B2 key not valid" to "Check the key below"
                403 -> "Access denied" to "Check the key's bucket"
                404 -> "Bucket not found" to "Check the bucket name"
                429 -> "Too many requests" to "Wait, then manual sync"
                502, 503, 504 -> "B2 not responding" to "Wait, then manual sync"
                507 -> "B2 storage full" to "Free space in B2"
                else -> "B2 error ${t.status}" to "Manual sync again"
            }
            is NoConnectionException, is UnknownHostException, is ConnectException, is SocketTimeoutException -> "No connection to B2" to "Check the network"
            is SSLException -> "Secure connection failed" to "Check the network"
            is StorageFullException -> "Device storage full" to "Free space on the device"
            is IOException -> "Network error" to "Check the network"
            is UserError -> (t.message ?: "Sync failed") to "Manual sync again"
            else -> "Sync failed" to "Manual sync again"
        }
        return "$cause\n$next"
    }

    /** Splits a stored sync failure into its two lines; older single-line text is split at its first sentence. */
    fun lines(stored: String): Pair<String, String?> {
        stored.indexOf('\n').takeIf { it >= 0 }?.let { return stored.substring(0, it) to stored.substring(it + 1) }
        stored.indexOf(". ").takeIf { it >= 0 }?.let { return stored.substring(0, it) to stored.substring(it + 2) }
        return stored to null
    }

    /** Messages for player errors, so an unsupported codec is not reported as a network error. */
    fun of(e: PlaybackException): String {
        val cause = e.cause
        if (cause is ApiException) return of(cause)
        return when (e.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "The connection was lost. Check the network and retry"
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
                val msg = cause?.message ?: ""
                when {
                    "401" in msg -> "B2 authorization expired. Retry"
                    "404" in msg -> "File not found. It may have been deleted"
                    else -> "Could not get the file ($msg)"
                }
            }
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "File not found"
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FAILED ->
                "This device cannot play this format (codec)"
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                "The file format is not supported or the file is damaged"
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> "Audio output failed"
            else -> "Could not play: ${e.errorCodeName}"
        }
    }
}

class StorageFullException(val needed: Long) : IOException("storage full")
