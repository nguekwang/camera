package dev.nguekwang.vnitas

import android.app.Instrumentation
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry

/** Using the app from outside, as a finger does: what the emulator tests share. */
abstract class PhoneTest {
    protected val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    protected val app = instrumentation.targetContext

    /** Gives the app what it would ask for on its first start. */
    protected fun grantAll() {
        for (p in listOf("CAMERA", "RECORD_AUDIO", "POST_NOTIFICATIONS")) shell("pm grant ${app.packageName} android.permission.$p")
    }

    /** The self-update would open its own screens over the app. */
    protected fun offline() {
        shell("svc wifi disable")
        shell("svc data disable")
    }

    protected fun shell(command: String): String =
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { it.readBytes().decodeToString() }

    /**
     * What is on the screen now. Android keeps a copy of it for the test, and a copy made while one
     * screen slides over another can stay: the editor is open, but the list is still reported.
     */
    protected fun root(): AccessibilityNodeInfo? {
        if (Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
        return instrumentation.uiAutomation.rootInActiveWindow
    }

    /** What has [name] as its description or text, or the view with that id. */
    protected fun find(
        name: String, id: Boolean = false, n: AccessibilityNodeInfo? = root(),
    ): AccessibilityNodeInfo? {
        n ?: return null
        val hit = if (id) n.viewIdResourceName?.endsWith(":id/$name") == true
        else n.contentDescription?.toString() == name || n.text?.toString() == name
        if (hit) return n
        return (0 until n.childCount).firstNotNullOfOrNull { i -> n.getChild(i)?.let { find(name, id, it) } }
    }

    /** Presses what has [name] as its description or text, or the view with that id. */
    protected fun press(name: String, id: Boolean = false) {
        Log.i(TAG, "press $name")
        waitFor("Not on the screen: $name", 15_000) {
            var n = find(name, id)
            while (n != null && !n.isClickable) n = n.parent
            n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        SystemClock.sleep(1000)
    }

    /**
     * Opens the app and waits for its tabs. Without a save folder the camera tab first opens
     * Android's folder picker, and Back leaves it. Back is pressed only there: pressed while the
     * app is still loading, it would leave the app.
     */
    protected fun openApp() {
        var startedAt = launch()
        waitFor("The app did not open", 60_000) {
            if (find("officina") != null) return@waitFor true
            val front = root()?.packageName?.toString()
            if (front?.endsWith(".documentsui") == true) {
                shell("input keyevent KEYCODE_BACK")
                SystemClock.sleep(1500)
            } else if (front != app.packageName && SystemClock.elapsedRealtime() - startedAt > 10_000) {
                startedAt = launch()
            }
            false
        }
    }

    /** Starts the app afresh, and returns when that was. */
    private fun launch(): Long {
        app.startActivity(
            Intent().setClassName(app, "dev.nguekwang.vnitas.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        SystemClock.sleep(4000)
        return SystemClock.elapsedRealtime()
    }

    protected fun screen(n: AccessibilityNodeInfo?): String {
        n ?: return ""
        val own = listOfNotNull(n.packageName?.takeIf { n.parent == null }, n.viewIdResourceName?.substringAfter(":id/"), n.contentDescription, n.text)
        return own.joinToString("/") + " " + (0 until n.childCount).joinToString("") { screen(n.getChild(it)) }
    }

    protected fun waitFor(what: String, ms: Long, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + ms
        while (!condition()) {
            if (SystemClock.elapsedRealtime() > end) {
                throw AssertionError("$what\nOn the screen: ${screen(root())}\n" +
                    shell("dumpsys media_session").lines().filter { "camera" in it }.joinToString("\n"))
            }
            SystemClock.sleep(200)
        }
    }

    protected companion object {
        const val TAG = "PhoneTest"
    }
}
