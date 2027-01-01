package dev.nguekwang.vnitas

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Updates the app from the GitHub Releases of [REPO].
 *
 * Every time the app comes to the front it reads the latest release (owner, 2026-12-31),
 * so releases published while the app was not used are skipped and only the latest is taken.
 * Drafts and pre-releases are skipped. If the release is newer than the installed version,
 * its APK is downloaded to the cache. The APK is installed
 * when the app goes to the background, so an update never cuts a recording short.
 *
 * On Android 12 and later the install needs no confirmation once this app is the one that
 * installed itself. The first time (the app was installed by a browser or file manager),
 * Android asks; the question is shown the next time the app comes to the front.
 * Installing needs "Install unknown apps" for this app; the settings page for it opens
 * when an update is waiting and the permission is missing.
 *
 * Nothing else is shown and no sound is made. Failures are dropped and tried again later.
 * The same signing key is enforced by Android, so only APKs from this key can replace the app.
 */
object SelfUpdate : DefaultLifecycleObserver {
    private const val REPO = "nguekwang/vnitas-mobile"
    private const val PREFS = "self_update"
    private const val KEY_CHECKED_AT = "checked_at"
    private const val KEY_ASK_USER = "ask_user"
    private const val APK = "update.apk"

    /**
     * Set by the app: true while music or a video plays. Nothing of the update happens then
     * (no install, no question from Android, no settings page); it waits for the next chance.
     */
    @Volatile var playing: () -> Boolean = { false }

    private lateinit var app: Context
    private val busy = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start(context: Context) {
        app = context.applicationContext
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        val prefs = prefs(app)
        val now = System.currentTimeMillis()
        if (!busy.compareAndSet(false, true)) return
        scope.launch {
            try {
                // Always the latest release only: an APK still waiting from an older release is
                // replaced by the latest one before anything is installed (owner, 2027-01-01).
                fetch()
                prefs.edit().putLong(KEY_CHECKED_AT, now).apply()
            } catch (_: Exception) {
                // Offline or GitHub unreachable: try again the next time.
            } finally {
                busy.set(false)
            }
            if (prefs.getBoolean(KEY_ASK_USER, false) && !playing()) {
                // Android wants a confirmation for this install; ask now that the app is in front.
                if (apk(app).exists()) install() else prefs.edit().putBoolean(KEY_ASK_USER, false).apply()
            }
        }
    }

    override fun onStop(owner: LifecycleOwner) = idle()

    /** Installs a downloaded update if the app is in the background and not busy. */
    fun idle() {
        if (!::app.isInitialized || inFront() || playing()) return
        if (!prefs(app).getBoolean(KEY_ASK_USER, false)) install()
    }

    /** Reads the latest release and downloads its APK when it is newer than this app. */
    private fun fetch() {
        val release = JSONObject(read("https://api.github.com/repos/$REPO/releases/latest"))
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return
        val version = release.getString("tag_name").removePrefix("v")
        val target = apk(app)
        if (!isNewer(version, installedVersion())) {
            target.delete()
            return
        }
        val assets = release.getJSONArray("assets")
        val url = (0 until assets.length())
            .map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk") }
            ?.getString("browser_download_url") ?: return
        if (!app.packageManager.canRequestPackageInstalls()) {
            if (playing() || !inFront()) return
            val settings = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${app.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(settings)
            return
        }
        if (target.exists() && prefs(app).getString("version", null) == version) return
        val part = File(app.cacheDir, "$APK.part")
        download(url, part)
        if (!part.renameTo(target)) throw IllegalStateException("rename failed")
        prefs(app).edit().putString("version", version).apply()
    }

    private fun install() {
        val file = apk(app)
        if (!file.exists()) return
        if (!busy.compareAndSet(false, true)) return
        scope.launch {
            try {
                val installer = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(app.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    session.openWrite(APK, 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                    val result = Intent(app, UpdateResult::class.java).setPackage(app.packageName)
                    val sender = PendingIntent.getBroadcast(
                        app, id, result,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                    ).intentSender
                    session.commit(sender)
                }
            } catch (_: Exception) {
                finish(app)
            } finally {
                busy.set(false)
            }
        }
    }

    internal fun askUserNextTime(context: Context) {
        prefs(context).edit().putBoolean(KEY_ASK_USER, true).apply()
    }

    /** Drops the downloaded APK, after an install that ended either way. */
    internal fun finish(context: Context) {
        apk(context).delete()
        prefs(context).edit().putBoolean(KEY_ASK_USER, false).remove("version").apply()
    }

    internal fun inFront(): Boolean =
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun installedVersion(): String =
        app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "0"

    /** True when [candidate] is a higher version than [current] (numbers compared part by part). */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun parts(version: String): List<Int> =
        version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun apk(context: Context) = File(context.cacheDir, APK)

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
        }

    private fun read(url: String): String {
        val connection = open(url)
        try {
            if (connection.responseCode != 200) throw IllegalStateException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun download(url: String, to: File) {
        val connection = open(url).apply { setRequestProperty("Accept", "application/octet-stream") }
        try {
            if (connection.responseCode != 200) throw IllegalStateException("HTTP ${connection.responseCode}")
            connection.inputStream.use { input -> to.outputStream().use { input.copyTo(it) } }
        } finally {
            connection.disconnect()
        }
    }
}

/** Receives the result of an install started by [SelfUpdate]. */
class UpdateResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm != null && SelfUpdate.inFront() && !SelfUpdate.playing()) {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else {
                    SelfUpdate.askUserNextTime(context)
                }
            }
            else -> SelfUpdate.finish(context)
        }
    }
}
