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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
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
 * Tapping the version in the temperatio tab ([updateNow]) does the same at once: it reads the
 * latest release and installs it with the app in front. Only then [step] says how far it is.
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
    private const val SEEN_MS = 700L

    /** How far an update asked for by a tap is; null when none was asked for. */
    sealed interface Step {
        data object Checking : Step
        data object Latest : Step
        data class Downloading(val version: String, val percent: Int) : Step

        /** Downloaded; it installs when [held] ends. */
        data class Waiting(val version: String) : Step
        data class Installing(val version: String) : Step
        data class Failed(val reason: String) : Step

        /** Something is going on right now: the turning mark shows. */
        val turning: Boolean get() = this is Checking || this is Downloading || this is Installing
    }

    private val _step = MutableStateFlow<Step?>(null)
    val step: StateFlow<Step?> = _step.asStateFlow()

    /** True from a tap on the version until its update ends either way. */
    @Volatile private var wanted = false

    /**
     * Set by the app: true while music or a video plays or the screen is recorded. Nothing of the update happens then
     * (no install, no question from Android, no settings page); it waits for the next chance.
     */
    @Volatile var held: () -> Boolean = { false }

    /** Set by the app: told why an install, or an update asked for by a tap, failed. */
    @Volatile var failed: (reason: String) -> Unit = {}

    private lateinit var app: Context
    private val busy = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start(context: Context) {
        app = context.applicationContext
        // A build signed with the debug key cannot be replaced by a release, and on the emulator
        // the update's settings page would cover the app during the tests.
        if (BuildConfig.BUILD_TYPE != "release") return
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        // What an earlier tap found may no longer hold.
        if (!wanted) _step.value = null
        val prefs = prefs(app)
        val now = System.currentTimeMillis()
        if (!busy.compareAndSet(false, true)) return
        scope.launch {
            try {
                // Always the latest release only: an APK still waiting from an older release is
                // replaced by the latest one before anything is installed (owner, 2027-01-01).
                fetch()
                prefs.edit().putLong(KEY_CHECKED_AT, now).apply()
            } catch (e: Exception) {
                // Offline or GitHub unreachable: try again the next time; only a tap hears of it.
                fail(reason(e))
            } finally {
                busy.set(false)
            }
            if (wanted) {
                proceed()
            } else if (prefs.getBoolean(KEY_ASK_USER, false) && !held()) {
                // Android wants a confirmation for this install; ask now that the app is in front.
                if (apk(app).exists()) install() else prefs.edit().putBoolean(KEY_ASK_USER, false).apply()
            }
        }
    }

    override fun onStop(owner: LifecycleOwner) = idle()

    /** Checks for an update now and installs it, also with the app in front. */
    fun updateNow() {
        if (wanted && _step.value !is Step.Waiting && _step.value != null) return
        wanted = true
        _step.value = Step.Checking
        // A check that is already running goes on to install by itself (onStart).
        if (!busy.compareAndSet(false, true)) return
        scope.launch {
            try {
                // The answer can come within a blink; leave the turning mark long enough to be seen.
                delay(SEEN_MS)
                fetch()
            } catch (e: Exception) {
                fail(reason(e))
            } finally {
                busy.set(false)
            }
            if (wanted) proceed()
        }
    }

    /** After the check a tap asked for: installs what was downloaded, or says there is nothing newer. */
    private fun proceed() {
        when {
            apk(app).exists() -> if (held()) _step.value = Step.Waiting(waitingVersion()) else install()
            // Android's settings page is open for the permission; the check runs again on return.
            !app.packageManager.canRequestPackageInstalls() && _step.value !is Step.Latest -> _step.value = null
            else -> {
                wanted = false
                _step.value = Step.Latest
            }
        }
    }

    private fun fail(reason: String) {
        if (!wanted) return
        wanted = false
        _step.value = Step.Failed(reason)
        failed(reason)
    }

    private fun reason(e: Exception): String = when (e) {
        is UnknownHostException, is ConnectException, is SocketTimeoutException -> "No connection to GitHub. Check the network"
        else -> "Update failed: ${e.message ?: e.javaClass.simpleName}"
    }

    private fun waitingVersion() = prefs(app).getString("version", null).orEmpty()

    /** Installs a downloaded update if nothing holds it and the app is in the background or a tap asked for it. */
    fun idle() {
        if (!::app.isInitialized || held()) return
        if (wanted) {
            if (_step.value is Step.Waiting) install()
            return
        }
        if (inFront()) return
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
            if (wanted) _step.value = Step.Latest
            return
        }
        val assets = release.getJSONArray("assets")
        val url = (0 until assets.length())
            .map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk") }
            ?.getString("browser_download_url") ?: throw IllegalStateException("the release has no APK yet")
        if (!app.packageManager.canRequestPackageInstalls()) {
            if ((held() && !wanted) || !inFront()) return
            val settings = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${app.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(settings)
            return
        }
        if (target.exists() && prefs(app).getString("version", null) == version) return
        val part = File(app.cacheDir, "$APK.part")
        download(url, part) { percent -> if (wanted) _step.value = Step.Downloading(version, percent) }
        if (!part.renameTo(target)) throw IllegalStateException("rename failed")
        prefs(app).edit().putString("version", version).apply()
    }

    private fun install() {
        val file = apk(app)
        if (!file.exists()) return
        if (!busy.compareAndSet(false, true)) return
        if (wanted) _step.value = Step.Installing(waitingVersion())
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
            } catch (e: Exception) {
                finish(app, reason(e))
            } finally {
                busy.set(false)
            }
        }
    }

    internal fun askUserNextTime(context: Context) {
        prefs(context).edit().putBoolean(KEY_ASK_USER, true).apply()
    }

    /** Drops the downloaded APK, after an install that ended either way. [failure] is null when it was not a failure. */
    internal fun finish(context: Context, failure: String? = null) {
        if (failure != null) if (wanted) fail(failure) else failed(failure)
        wanted = false
        if (_step.value is Step.Installing) _step.value = null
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

    private fun download(url: String, to: File, progress: (percent: Int) -> Unit) {
        val connection = open(url).apply { setRequestProperty("Accept", "application/octet-stream") }
        try {
            if (connection.responseCode != 200) throw IllegalStateException("HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                to.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        if (total > 0) progress((done * 100 / total).toInt())
                    }
                }
            }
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
                if (confirm != null && SelfUpdate.inFront() && !SelfUpdate.held()) {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else {
                    SelfUpdate.askUserNextTime(context)
                }
            }
            // Done, or the user said no to Android's question.
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> SelfUpdate.finish(context)
            else -> SelfUpdate.finish(
                context, "Update failed: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "not installed"}",
            )
        }
    }
}
