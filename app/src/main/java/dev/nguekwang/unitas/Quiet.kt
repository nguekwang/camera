package dev.nguekwang.unitas

import android.view.View
import android.view.ViewGroup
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

/** Shows the dialog with its buttons made [quiet]. */
fun AlertDialog.Builder.showQuietly(): AlertDialog =
    show().also { it.window?.decorView?.quiet() }
