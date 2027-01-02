package dev.nguekwang.vnitas

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.media.AudioManager
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Runs on an emulator against the debug build (the sleep-playback job). Starts each kind of playback,
 * leaves the app, turns the screen off, puts the phone into deep sleep (Doze) and checks that
 * Android still hears sound. The 40-second clip must also come to its end asleep, which shows
 * that it really plays on and is not only marked as playing. The buttons are pressed through
 * Android's accessibility, not the Compose test rule, which waits for the app to be idle and
 * never returns while it plays.
 */
@RunWith(AndroidJUnit4::class)
class SleepPlaybackTest : PhoneTest() {
    private val audio = app.getSystemService(AudioManager::class.java)
    private val power = app.getSystemService(PowerManager::class.java)

    private fun clip(to: File, asset: String = "clip.mp4"): File {
        to.parentFile!!.mkdirs()
        instrumentation.context.assets.open(asset).use { input -> to.outputStream().use { input.copyTo(it) } }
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
        Log.i(TAG, "sound; going to sleep")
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
        Log.i(TAG, "still sound after $seconds s asleep")
    }

    private fun endsAsleep() {
        waitFor("The clip did not come to its end asleep", 60_000) { !audio.isMusicActive }
        Log.i(TAG, "came to its end asleep")
        assertFalse(power.isInteractive)
    }

    @Before fun prepare() {
        instrumentation.uiAutomation.serviceInfo = instrumentation.uiAutomation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }
        for (p in listOf("CAMERA", "RECORD_AUDIO", "POST_NOTIFICATIONS")) shell("pm grant ${app.packageName} android.permission.$p")
        // Offline: the self-update would open its own screens over the app.
        shell("svc wifi disable")
        shell("svc data disable")
        shell("locksettings set-disabled true")
        shell("input keyevent KEYCODE_WAKEUP")
        waitFor("Something else plays", 15_000) { !audio.isMusicActive }
    }

    @After fun wake() {
        shell("dumpsys deviceidle unforce")
        shell("dumpsys battery reset")
        shell("input keyevent KEYCODE_WAKEUP")
        // A fresh screen closes the one that plays; its sound must end with it.
        openApp()
        waitFor("The sound went on after its screen closed", 10_000) { !audio.isMusicActive }
        File(app.filesDir, "snaps").deleteRecursively()
        File(app.filesDir, "studio").deleteRecursively()
    }

    @Test fun video() {
        val file = clip(File(app.filesDir, "test/clip.mp4"))
        app.startActivity(
            Intent().setClassName(app, "dev.nguekwang.vnitas.ui.video.VideoPlayerActivity")
                .putExtra("path", file.path).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        playsAsleep()
        endsAsleep()
    }

    @Test fun snap() {
        clip(File(app.filesDir, "snaps/SNAP_20270101_000000.mp4"))
        openApp()
        press("snaps_button", id = true)
        playsAsleep()
        endsAsleep()
    }

    @Test fun studioSong() {
        work("music", """{"tempo":120,"bars":1,"tracks":[{"instrument":"SINE","notes":[{"step":0,"pitch":60,"length":16}]}]}""", "Song")
        openWork("music", "Song")
        playsAsleep()
    }

    @Test fun studioMovie() {
        val dir = work("video", """{"width":1080,"height":1080,"clips":[{"source":"own_1.mp4","image":false,"sourceMs":40000}],"music":{"source":"own_2.m4a","volume":0.5}}""", "Movie")
        clip(File(dir, "own_1.mp4"))
        clip(File(dir, "own_2.m4a"), "music.m4a")
        openWork("video", "Movie")
        playsAsleep()
        endsAsleep()
    }

    /** The editor closes and the other tabs open: the song is still heard. */
    @Test fun studioSongInOtherTabs() {
        work("music", """{"tempo":120,"bars":1,"tracks":[{"instrument":"SINE","notes":[{"step":0,"pitch":60,"length":16}]}]}""", "Song")
        openWork("music", "Song")
        waitFor("No sound", 30_000) { audio.isMusicActive }
        shell("input keyevent KEYCODE_BACK")
        for (tab in listOf("horrea", "temperatio", "fons")) {
            press(tab)
            repeat(5) {
                SystemClock.sleep(1000)
                waitFor("The sound stopped on $tab", 1500) { audio.isMusicActive }
            }
        }
    }

    private fun openWork(kind: String, name: String) {
        openApp()
        press("officina")
        press(kind)
        press(name)
        press("Play")
    }

    private companion object {
        const val TAG = "SleepPlayback"
    }
}
