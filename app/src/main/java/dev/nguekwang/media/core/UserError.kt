package dev.nguekwang.media.core

import androidx.media3.common.PlaybackException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** An error the user can understand. [message] is shown as is. */
class UserError(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Thrown when the API server answers with an error body. */
class ApiException(val status: Int, val code: String, message: String) : IOException(message)

/** Thrown when the app has not been set up yet. */
class NotConfiguredException : IOException("The API server URL and token are not set. Enter them in Settings")

object ErrorText {
    fun of(t: Throwable): String = when (t) {
        is UserError -> t.message ?: "An error occurred"
        is NotConfiguredException -> t.message!!
        is ApiException -> when (t.status) {
            401 -> "Authentication failed. Check the token in Settings"
            403 -> "Access denied (${t.message})"
            404 -> "File not found. It may have been deleted"
            409 -> t.message ?: "A file with the same name already exists"
            413 -> t.message ?: "The file is too large"
            429 -> t.message ?: "Too many requests. Wait a while and retry"
            502, 503, 504 -> "Could not connect to B2: ${t.message}"
            507 -> "B2 storage limit reached"
            else -> "API server error (${t.status}): ${t.message}"
        }
        is UnknownHostException -> "Server not found. Check the network and the API server URL"
        is ConnectException -> "Cannot connect to the API server"
        is SocketTimeoutException -> "The connection timed out"
        is SSLException -> "Could not establish a secure (HTTPS) connection"
        is StorageFullException -> "Not enough free space on the device (${Format.size(t.needed)} needed)"
        is IOException -> "Network error: ${t.message ?: t.javaClass.simpleName}"
        else -> t.message ?: t.javaClass.simpleName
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
