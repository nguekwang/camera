package dev.nguekwang.vnitas.data.local

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import dev.nguekwang.vnitas.SaveFolder
import java.io.File

/** A top of local://: the built-in storage, a memory card, or the folder chosen as the root. */
data class Volume(val root: File, val removable: Boolean)

/**
 * Access to the device's own files. Android 11 and later: the "All files
 * access" switch, turned on by the user in Android's settings. Android 8 to
 * 10: the storage permissions. Nothing is asked until the device-files screen
 * is opened.
 */
object StorageAccess {

    /** Storage permissions asked at run time on Android 8 to 10. */
    val legacyPermissions = arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    val usesSettingsScreen: Boolean get() = Build.VERSION.SDK_INT >= 30

    /** Tests only: the answer of [granted], since a test cannot turn the switch on. */
    @androidx.annotation.VisibleForTesting
    var grantedForTest: Boolean? = null

    fun granted(context: Context): Boolean =
        grantedForTest ?: if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else legacyPermissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    /** Android's settings page with this app's "All files access" switch (Android 11 and later). */
    @androidx.annotation.RequiresApi(30)
    fun settingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))

    /** Fallback when a phone has no per-app page: the list of all apps. */
    @androidx.annotation.RequiresApi(30)
    fun settingsListIntent(): Intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)

    /**
     * Where local:// starts: only the folder chosen in temperatio ([SaveFolder]); until one is
     * chosen, the built-in storage first, then memory cards that are mounted now.
     */
    fun volumes(context: Context): List<Volume> {
        val out = ArrayList<Volume>()
        @Suppress("DEPRECATION")
        val primary = Environment.getExternalStorageDirectory()
        SaveFolder(context).file?.let { return listOf(Volume(it, removable = !it.startsWith(primary))) }
        out += Volume(primary, removable = false)
        // App-specific folders exist on every mounted volume; their root is the volume.
        context.getExternalFilesDirs(null).filterNotNull().forEach { dir ->
            val root = File(dir.absolutePath.substringBefore("/Android/data/"))
            if (out.none { it.root.absolutePath == root.absolutePath } && root.isDirectory) {
                out += Volume(root, removable = true)
            }
        }
        return out
    }

    /** A content:// link other apps can open (share, open with). */
    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}
