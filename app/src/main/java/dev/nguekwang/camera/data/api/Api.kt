package dev.nguekwang.camera.data.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.RequestBody

/** One file as the app sees it. Names are relative to the configured folder. */
@Serializable
data class FileDto(
    val id: String = "",
    val name: String,
    val size: Long = 0,
    val contentType: String = "",
    val uploaded: Long = 0,
    val sha1: String? = null,
    val isFolder: Boolean = false,
)

@Serializable
data class FileListDto(val files: List<FileDto> = emptyList(), val next: String? = null)

/** What the connection test shows: bucket, folder, read or write, download host. */
data class InfoDto(val bucket: String, val prefix: String = "", val role: String, val downloadHost: String = "")

data class DownloadTokenDto(val token: String, val baseUrl: String, val expiresAt: Long)

data class RenameReq(val id: String, val newName: String)

data class IdReq(val id: String)

data class FolderReq(val path: String)

/**
 * Everything the app does with the bucket. Implemented by [B2Direct], which
 * talks to the B2 native API straight from the device (no server in between).
 */
interface ApiService {
    suspend fun info(): InfoDto

    suspend fun list(
        prefix: String? = null,
        start: String? = null,
        limit: Int = 1000,
        delimiter: String? = null,
    ): FileListDto

    suspend fun file(id: String): FileDto

    suspend fun downloadToken(): DownloadTokenDto

    suspend fun rename(req: RenameReq): FileDto

    suspend fun delete(req: IdReq)

    suspend fun folder(req: FolderReq): FileDto

    /** Streams [body] to B2. [body] must report its length. */
    suspend fun upload(name: String, body: RequestBody): FileDto
}

val ApiJson = Json { ignoreUnknownKeys = true; explicitNulls = false }
