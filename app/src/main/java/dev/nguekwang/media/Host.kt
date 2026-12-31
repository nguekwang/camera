package dev.nguekwang.media

import android.app.Activity
import android.content.Context
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * What the camera side of fons gives Promus. Promus (dev.nguekwang.media) does not call the
 * camera's code (dev.nguekwang.camera) directly; the app fills these in when it starts (CameraApp).
 */
object Host {
    /** The app's version, for the settings screen and the user agent. */
    @Volatile var versionName: String = "0"
    @Volatile var versionCode: Int = 0

    /** Called when playback stops, so a waiting app update can install. */
    @Volatile var onPlaybackIdle: () -> Unit = {}

    /** The camera's folders, shown on the settings screen. */
    @Volatile var folders: List<Folder> = emptyList()

    /**
     * Makes the file a finished studio work is saved to (an image, a song or a movie): in the
     * event folder while an event runs, otherwise in the camera's save folder. [kind] is
     * "image", "music" or "video"; the app names the file. Null when no folder is chosen.
     */
    @Volatile var createOutput: (context: Context, kind: String, mime: String, extension: String) -> android.net.Uri? =
        { _, _, _, _ -> null }

    /**
     * A folder the camera uses. [label] is its path for the screen (null while none is chosen);
     * [pick] opens Android's folder picker.
     */
    class Folder(
        val icon: ImageVector,
        val description: String,
        val label: (Context) -> String?,
        val pick: (Activity) -> Unit,
    )
}
