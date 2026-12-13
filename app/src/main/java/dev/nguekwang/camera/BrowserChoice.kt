package dev.nguekwang.camera

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** The browser app the user chose for opening scanned codes, kept across restarts. */
class BrowserChoice(private val context: Context) {
    data class App(val label: String, val pkg: String)

    private val prefs = context.getSharedPreferences("browser", Context.MODE_PRIVATE)

    var pkg: String?
        get() = prefs.getString(KEY, null)
        set(value) = prefs.edit().putString(KEY, value).apply()

    fun installed(): List<App> {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val pm = context.packageManager
        return pm.queryIntentActivities(probe, PackageManager.MATCH_ALL)
            .map { App(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    fun chosen(): App? {
        val p = pkg ?: return null
        return installed().firstOrNull { it.pkg == p }
    }

    /** Opens the URI in the chosen browser. Returns false when that browser is gone. */
    fun open(uri: Uri): Boolean {
        val p = pkg ?: return false
        val intent = Intent(Intent.ACTION_VIEW, uri)
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(p)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            pkg = null
            false
        }
    }

    private companion object {
        const val KEY = "package"
    }
}
