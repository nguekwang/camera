package dev.nguekwang.vnitas

import android.app.Instrumentation
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry

/** Using the app from outside, as a finger does: what the emulator tests that run on the debug build share. */
abstract class PhoneTest {
    protected val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    protected val app = instrumentation.targetContext

    protected fun shell(command: String): String =
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { it.readBytes().decodeToString() }

    /** What has [name] as its description or text, or the view with that id. */
    protected fun find(
        name: String, id: Boolean = false, n: AccessibilityNodeInfo? = instrumentation.uiAutomation.rootInActiveWindow,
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

    protected fun openApp() {
        app.startActivity(
            Intent().setClassName(app, "dev.nguekwang.vnitas.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        SystemClock.sleep(4000)
        // Without a save folder the camera tab first opens Android's folder picker. Back leaves it.
        repeat(6) {
            if (find("officina") != null) return
            shell("input keyevent KEYCODE_BACK")
            SystemClock.sleep(1500)
        }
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
                throw AssertionError("$what\nOn the screen: ${screen(instrumentation.uiAutomation.rootInActiveWindow)}\n" +
                    shell("dumpsys media_session").lines().filter { "camera" in it }.joinToString("\n"))
            }
            SystemClock.sleep(200)
        }
    }

    protected companion object {
        const val TAG = "PhoneTest"
    }
}
