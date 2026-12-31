package dev.nguekwang.camera

import android.app.Activity
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Screenshot
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.media.App
import dev.nguekwang.media.Host
import dev.nguekwang.media.playback.PlaybackService

/**
 * One app, two launcher icons: fons (the camera, [MainActivity]) and Promus (the media library,
 * dev.nguekwang.media.MainActivity). Promus's [App] sets up the library; this adds the camera.
 */
@UnstableApi
class CameraApp : App() {
    override fun onCreate() {
        super.onCreate()
        Snaps.clear(this)
        Screenshots.schedule(this)
        Host.versionName = BuildConfig.VERSION_NAME
        Host.versionCode = BuildConfig.VERSION_CODE
        Host.onPlaybackIdle = { SelfUpdate.idle() }
        Host.folders = listOf(
            folder(SaveFolder.ROOT, Icons.Filled.CreateNewFolder, getString(R.string.save_folder)),
            folder(SaveFolder.SCREENSHOTS, Icons.Filled.Screenshot, getString(R.string.screenshots)),
        )
        // Studio works are saved like photos: the event folder, otherwise the save folder.
        Host.createOutput = { context, kind, mime, extension ->
            val parent = EventStore(context).current?.folder
                ?: SaveFolder(context, SaveFolder.ROOT).uri?.let(SaveFolder::rootDocument)
            parent?.let { Docs.create(context, it, mime, FileNaming.creationName(kind, extension)) }
        }
        // Install updates only while nothing plays in the background.
        SelfUpdate.mayInstall = { !PlaybackService.running }
        SelfUpdate.start(this)
    }

    private fun folder(key: String, icon: androidx.compose.ui.graphics.vector.ImageVector, description: String) =
        Host.Folder(
            icon = icon,
            description = description,
            label = { SaveFolder(it, key).uri?.let(SaveFolder::label) },
            pick = { activity: Activity ->
                activity.startActivity(Intent(activity, FolderPickActivity::class.java).putExtra(FolderPickActivity.KEY, key))
            },
        )
}
