package dev.nguekwang.camera

import android.content.Context

/**
 * Sends a finished event folder to the user's own server.
 * The server is not set up yet, so nothing is sent: the files stay in the event folder.
 * Replace [NotConfigured] with a real implementation once the server's protocol is decided.
 */
interface Uploader {
    /** Returns null when the event was sent, or a short reason when it was not. */
    suspend fun upload(context: Context, event: Event): String?
}

object NotConfigured : Uploader {
    override suspend fun upload(context: Context, event: Event): String? =
        "No upload server is set up yet"
}
