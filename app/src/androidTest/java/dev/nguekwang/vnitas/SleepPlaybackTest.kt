package dev.nguekwang.vnitas

import android.Manifest
import android.app.Instrumentation
import android.content.Intent
import android.media.AudioManager
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs on an emulator against the r8check build, like [R8TabsTest]. Starts each kind of playback,
 * leaves the app, turns the screen off, puts the phone into deep sleep (Doze) and checks that
 * Android still hears sound. The 40-second clip must also come to its end asleep, which shows
 * that it really plays on and is not only marked as playing. The app's own classes are not used
 * for the content, because R8 renames them.
 */
@RunWith(AndroidJUnit4::class)
class SleepPlaybackTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS,
        ))
        .around(compose)

    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private val power = app.getSystemService(PowerManager::class.java)

    private fun shell(command: String): String =
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { it.readBytes().decodeToString() }

    private fun waitFor(what: String, ms: Long, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + ms
        while (!condition()) {
            if (SystemClock.elapsedRealtime() > end) {
                throw AssertionError("$what\n" + shell("dumpsys media_session").take(6000))
            }
            SystemClock.sleep(200)
        }
    }

    private fun clip(to: File): File {
        to.parentFile!!.mkdirs()
        instrumentation.context.assets.open("clip.mp4").use { input -> to.outputStream().use { input.copyTo(it) } }
        return to
    }

    private fun work(kind: String, project: String, name: String): File {
        val dir = File(app.filesDir, "studio/$kind/test").apply { mkdirs() }
        File(dir, "meta.json").writeText("""{"id":"test","name":"$name","created":1,"modified":1}""")
        File(dir, "project.json").writeText(project)
        return dir
    }

    /** Sound is heard, and still is after [seconds] of deep sleep. */
    private fun playsAsleep(seconds: Int = 12) {
        waitFor("No sound before sleep", 30_000) { audio.isMusicActive }
        shell("input keyevent KEYCODE_HOME")
        shell("dumpsys battery unplug")
        shell("input keyevent KEYCODE_SLEEP")
        waitFor("The screen stayed on", 10_000) { !power.isInteractive }
        shell("dumpsys deviceidle force-idle")
        assertTrue("Not in deep sleep", shell("dumpsys deviceidle get deep").contains("IDLE"))
        repeat(seconds) {
            SystemClock.sleep(1000)
            waitFor("The sound stopped after $it s asleep", 1500) { audio.isMusicActive }
        }
        assertFalse(power.isInteractive)
    }

    private fun endsAsleep() {
        waitFor("The clip did not come to its end asleep", 60_000) { !audio.isMusicActive }
        assertFalse(power.isInteractive)
    }

    @Before fun quiet() = waitFor("Something else plays", 15_000) { !audio.isMusicActive }

    @After fun wake() {
        shell("dumpsys deviceidle unforce")
        shell("dumpsys battery reset")
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        File(app.filesDir, "snaps").deleteRecursively()
        File(app.filesDir, "studio").deleteRecursively()
    }

    @Test fun video() {
        val file = clip(File(app.filesDir, "test/clip.mp4"))
        val activity = instrumentation.startActivitySync(
            Intent().setClassName(app, "dev.nguekwang.vnitas.ui.video.VideoPlayerActivity")
                .putExtra("path", file.path).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        playsAsleep()
        endsAsleep()
        instrumentation.runOnMainSync { activity.finish() }
    }

    @Test fun snap() {
        clip(File(app.filesDir, "snaps/SNAP_20270101_000000.mp4"))
        compose.runOnUiThread {
            val id = app.resources.getIdentifier("snaps_button", "id", app.packageName)
            compose.activity.findViewById<View>(id).performClick()
        }
        playsAsleep()
        endsAsleep()
    }

    @Test fun studioSong() {
        work("music", """{"tempo":120,"bars":1,"tracks":[{"instrument":"SINE","notes":[{"step":0,"pitch":60,"length":16}]}]}""", "Song")
        openWork("music", "Song")
        playsAsleep()
    }

    @Test fun studioMovie() {
        val dir = work("video", """{"width":1080,"height":1080,"clips":[{"source":"own_1.mp4","image":false,"sourceMs":40000}]}""", "Movie")
        clip(File(dir, "own_1.mp4"))
        openWork("video", "Movie")
        playsAsleep()
        endsAsleep()
    }

    private fun openWork(kind: String, name: String) {
        compose.onNodeWithContentDescription("officina").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(kind).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(name).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Play").performClick()
    }
}
