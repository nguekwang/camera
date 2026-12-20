package dev.nguekwang.camera

import android.content.Context

/** Sends a completed event's folder somewhere. Returns null on success, or why it was skipped. */
interface Uploader {
    suspend fun upload(context: Context, event: Event): String?
}

/** The upload server is not decided yet. */
object NotConfigured : Uploader {
    override suspend fun upload(context: Context, event: Event): String? =
        "No upload server is set up yet"
}
