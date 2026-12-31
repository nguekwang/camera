package dev.nguekwang.unitas.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.unitas.AppContainer
import dev.nguekwang.unitas.core.MediaKind
import dev.nguekwang.unitas.core.MediaTypes
import dev.nguekwang.unitas.data.db.MediaFile
import java.io.File

@UnstableApi
object MediaItems {
    /** Cache key: the file path and id, so a re-upload under the same name is not served stale. */
    fun cacheKey(file: MediaFile): String = "b2:${file.fileId}:${file.path}"

    suspend fun playable(c: AppContainer, file: MediaFile, withSubtitles: Boolean = false): MediaItem {
        val uri = c.repository.playableUri(file)
        val builder = MediaItem.Builder()
            .setMediaId(file.path)
            .setUri(uri)
            .setCustomCacheKey(cacheKey(file))
            .setMediaMetadata(metadata(file))
        MediaTypes.playerMimeType(file.path)?.let { builder.setMimeType(it) }
        if (withSubtitles) {
            val base = c.mediaBaseUrl()
            val subs = c.repository.subtitlesFor(file).mapNotNull { s ->
                val mime = MediaTypes.subtitleMimeType(s.path) ?: return@mapNotNull null
                // "movie.ja.srt" -> language "ja"
                val lang = s.name.removePrefix(file.name.substringBeforeLast('.') + ".").substringBeforeLast('.', "")
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(c.downloadAuth.urlFor(base, s.path)))
                    .setMimeType(mime)
                    .setLabel(s.name)
                    .apply { if (lang.isNotEmpty()) setLanguage(lang) }
                    .build()
            }
            if (subs.isNotEmpty()) builder.setSubtitleConfigurations(subs)
        }
        return builder.build()
    }

    fun metadata(file: MediaFile): MediaMetadata = MediaMetadata.Builder()
        .setTitle(file.displayTitle)
        .setDisplayTitle(file.displayTitle)
        .setArtist(file.artist?.takeIf { it.isNotBlank() })
        .setAlbumTitle(file.album?.takeIf { it.isNotBlank() } ?: file.albumKey)
        .setTrackNumber(file.trackNo)
        .setArtworkUri(file.artPath?.let { Uri.fromFile(File(it)) })
        .setIsPlayable(true)
        .setIsBrowsable(false)
        .setMediaType(
            when (file.mediaKind) {
                MediaKind.AUDIO -> MediaMetadata.MEDIA_TYPE_MUSIC
                MediaKind.VIDEO -> MediaMetadata.MEDIA_TYPE_VIDEO
                else -> MediaMetadata.MEDIA_TYPE_MIXED
            }
        )
        .build()

    fun folderItem(id: String, title: String): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        )
        .build()
}
