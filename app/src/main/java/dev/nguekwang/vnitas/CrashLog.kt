package dev.nguekwang.vnitas

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.io.File

/**
 * Keeps the last crash on the phone, so it can be read without a computer: the next start shows
 * it once, already copied to the clipboard, to paste to the developer. Nothing leaves the phone.
 */
object CrashLog {
    private fun file(context: Context) = File(context.filesDir, "last-crash.txt")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                file(app).writeText(
                    "VNITAS-mobile ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) Android ${android.os.Build.VERSION.SDK_INT} " +
                        "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n${Fixed.dateTime()} thread ${thread.name}\n" +
                        e.stackTraceToString().take(20_000)
                )
            }
            previous?.uncaughtException(thread, e)
        }
    }

    /** Shows the last crash once, copied to the clipboard. */
    fun showIfAny(activity: Activity) {
        val f = file(activity)
        if (!f.exists()) return
        val text = runCatching { f.readText() }.getOrDefault("")
        f.delete()
        if (text.isBlank()) return
        activity.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("VNITAS-mobile crash", text))
        val view = TextView(activity).apply {
            this.text = text
            setTextIsSelectable(true)
            textSize = 10f
            setPadding(32, 16, 32, 16)
        }
        AlertDialog.Builder(activity)
            .setTitle("\u26A0 \u2398")
            .setView(android.widget.ScrollView(activity).apply { addView(view) })
            .setPositiveButton(R.string.ok, null)
            .showQuietly()
    }
}
