package dev.nguekwang.unitas

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/**
 * The app is silent: no touch sound, no vibration and no press animation on this
 * view and everything inside it. The press ripple is turned off in the theme
 * (colorControlHighlight is transparent).
 */
fun View.quiet() {
    isSoundEffectsEnabled = false
    isHapticFeedbackEnabled = false
    stateListAnimator = null
    if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).quiet()
}

/** Shows the dialog with its buttons made [quiet] and its contents [centered]. */
fun AlertDialog.Builder.showQuietly(): AlertDialog =
    show().also { it.window?.decorView?.quiet(); it.centered() }

/**
 * Everything centered, across and down (AGENTS.md). The platform dialog puts the symbol and title
 * at the top left and the buttons at the bottom right; here the symbol and title, the message, a
 * text field and the buttons are all centered. A blank title (" ") is hidden, so the symbol
 * alone sits in the middle.
 */
fun AlertDialog.centered() {
    findViewById<LinearLayout>(androidx.appcompat.R.id.title_template)?.gravity = Gravity.CENTER
    findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.let { t ->
        t.layoutParams = t.layoutParams.apply { width = ViewGroup.LayoutParams.WRAP_CONTENT }
        t.gravity = Gravity.CENTER
        if (t.text.isNullOrBlank()) t.visibility = View.GONE
    }
    findViewById<TextView>(android.R.id.message)?.gravity = Gravity.CENTER
    window?.decorView?.let(::centerFields)
    findViewById<View>(androidx.appcompat.R.id.spacer)?.visibility = View.GONE
    (findViewById<View>(android.R.id.button1)?.parent as? LinearLayout)?.gravity = Gravity.CENTER
}

private fun centerFields(view: View) {
    if (view is EditText) view.gravity = Gravity.CENTER
    if (view is ViewGroup) for (i in 0 until view.childCount) centerFields(view.getChildAt(i))
}
