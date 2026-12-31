package dev.nguekwang.unitas.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.activity.compose.setContent
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import dev.nguekwang.unitas.DialogField
import dev.nguekwang.unitas.FileNaming
import dev.nguekwang.unitas.R
import dev.nguekwang.unitas.isSentence
import dev.nguekwang.unitas.showQuietly
import dev.nguekwang.unitas.ui.common.NameDialog
import dev.nguekwang.unitas.ui.theme.UnitasTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Dialogs: no shadow, and the symbol, field and buttons centered (AGENTS.md). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi", application = android.app.Application::class)
class DialogCenterTest {
    private fun idle() = repeat(10) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(50) }

    private fun save(view: View, name: String) {
        if (view.width <= 0 || view.height <= 0) return
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = File("build/screens").apply { mkdirs() }
        File(out, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun cameraDialogIsCenteredAndFlat() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_Unitas)
        val activity = controller.setup().get()
        val field = DialogField(activity, activity.getString(R.string.event_name_hint))
        val input = field.input
        val dialog = AlertDialog.Builder(activity)
            .setIcon(R.drawable.ic_event_start)
            .setTitle(" ")
            .setView(field.frame)
            .setPositiveButton(R.string.start, null)
            .setNegativeButton(R.string.cancel, null)
            .showQuietly()
            .also { field.attach(it) { typed -> FileNaming.eventName(typed) != null } }
        idle()
        // A visible text box with its hint; OK hidden until a usable name is typed.
        assertEquals("Event name", input.hint.toString())
        assertNotNull(input.background)
        assertEquals(View.INVISIBLE, dialog.getButton(AlertDialog.BUTTON_POSITIVE).visibility)
        save(dialog.window!!.decorView, "dialog-event-empty.png")
        input.setText("  ")
        assertEquals(View.INVISIBLE, dialog.getButton(AlertDialog.BUTTON_POSITIVE).visibility)
        input.setText("trip")
        idle()
        assertEquals(View.VISIBLE, dialog.getButton(AlertDialog.BUTTON_POSITIVE).visibility)
        assertEquals(0f, dialog.window!!.decorView.elevation)
        assertEquals(View.GONE, dialog.findViewById<View>(androidx.appcompat.R.id.alertTitle)!!.visibility)
        assertEquals(Gravity.CENTER, dialog.findViewById<LinearLayout>(androidx.appcompat.R.id.title_template)!!.gravity)
        assertEquals(Gravity.CENTER, input.gravity)
        // The symbol alone is in the middle across: no gap kept on its right for a title.
        val icon = dialog.findViewById<View>(android.R.id.icon)!!
        val row = dialog.findViewById<View>(androidx.appcompat.R.id.title_template)!!
        assertEquals(row.width / 2f, icon.left + icon.width / 2f, 1f)
        assertEquals(View.GONE, dialog.findViewById<View>(androidx.appcompat.R.id.spacer)!!.visibility)
        assertEquals(Gravity.CENTER, (dialog.getButton(AlertDialog.BUTTON_POSITIVE).parent as LinearLayout).gravity)
        save(dialog.window!!.decorView, "dialog-camera-event.png")
        controller.pause().stop().destroy()
    }

    @Test
    fun sentenceStartsLeft() {
        org.junit.Assert.assertTrue(isSentence("Deleted for good."))
        org.junit.Assert.assertTrue(isSentence("\u524a\u9664\u3057\u307e\u3059\u3002"))
        org.junit.Assert.assertFalse(isSentence("photo.jpg "))
        org.junit.Assert.assertFalse(isSentence("2026-12-31_event"))
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_Unitas)
        val activity = controller.setup().get()
        val dialog = AlertDialog.Builder(activity)
            .setIcon(R.drawable.ic_delete)
            .setTitle("audio.m4a")
            .setMessage(R.string.audio_discard_message)
            .setPositiveButton(R.string.delete, null)
            .setNegativeButton(R.string.cancel, null)
            .showQuietly()
        idle()
        val message = dialog.findViewById<android.widget.TextView>(android.R.id.message)!!
        assertEquals(Gravity.START or Gravity.CENTER_VERTICAL, message.gravity)
        save(dialog.window!!.decorView, "dialog-camera-sentence.png")
        controller.pause().stop().destroy()
    }

    @Test
    fun composeDialogShot() {
        val controller = Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java).setup()
        controller.get().setContent { UnitasTheme { NameDialog(Icons.Filled.CreateNewFolder, "", onDismiss = {}) {} } }
        idle()
        val dialog = ShadowDialog.getLatestDialog()
        assertNotNull(dialog)
        save(dialog.window!!.decorView, "dialog-compose-name.png")
        controller.pause().stop().destroy()
    }
}
