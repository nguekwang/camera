package dev.nguekwang.vnitas

import android.content.Context
import android.content.ContextWrapper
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

/**
 * A screen that hides its controls while a dialog is over it. Nothing shades the screen behind a
 * dialog, so controls of other shapes would stick out around its edge.
 */
interface DialogHost {
    /** Called with true when a dialog opens and with false when it closes, once each per dialog. */
    fun onDialog(open: Boolean)
}

/** The [DialogHost] this context belongs to, if any. */
fun Context.dialogHost(): DialogHost? =
    generateSequence(this) { (it as? ContextWrapper)?.baseContext }.firstNotNullOfOrNull { it as? DialogHost }

/** Shows the dialog with its buttons made [quiet] and its contents [centered], and tells the [DialogHost]. */
fun AlertDialog.Builder.showQuietly(): AlertDialog =
    show().also {
        it.window?.decorView?.run {
            quiet()
            context.dialogHost()?.let(::tellWhileAttached)
        }
        it.centered()
    }

/** Follows the window itself, so the dialog's one dismiss listener stays free for the caller. */
private fun View.tellWhileAttached(host: DialogHost) {
    if (isAttachedToWindow) host.onDialog(true)
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = host.onDialog(true)
        override fun onViewDetachedFromWindow(v: View) = host.onDialog(false)
    })
}

/**
 * Everything centered, across and down (AGENTS.md). The platform dialog puts the symbol and title
 * at the top left and the buttons at the bottom right; here the symbol and title, the message, a
 * text field and the buttons are all centered, except a message that is a sentence, which starts
 * at the left. A blank title (" ") is hidden, so the symbol
 * alone sits in the middle.
 */
fun AlertDialog.centered() {
    window?.setGravity(Gravity.CENTER)
    findViewById<LinearLayout>(androidx.appcompat.R.id.title_template)?.gravity = Gravity.CENTER
    findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.let { t ->
        t.layoutParams = t.layoutParams.apply { width = ViewGroup.LayoutParams.WRAP_CONTENT }
        t.gravity = Gravity.CENTER
        if (t.text.isNullOrBlank()) {
            t.visibility = View.GONE
            // The symbol keeps a gap on its right for the title; with no title it would sit
            // left of the middle.
            findViewById<View>(android.R.id.icon)?.let { icon ->
                (icon.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                    lp.marginStart = 0; lp.marginEnd = 0; lp.leftMargin = 0; lp.rightMargin = 0
                    icon.layoutParams = lp
                }
                icon.setPadding(0, icon.paddingTop, 0, icon.paddingBottom)
            }
        }
    }
    // A sentence (ends with a full stop) is the one exception and starts at the left (owner, 2026-12-31).
    findViewById<TextView>(android.R.id.message)?.let { m ->
        m.gravity = if (isSentence(m.text)) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
    }
    window?.decorView?.let(::centerFields)
    findViewById<View>(androidx.appcompat.R.id.spacer)?.visibility = View.GONE
    (findViewById<View>(android.R.id.button1)?.parent as? LinearLayout)?.gravity = Gravity.CENTER
}

private fun centerFields(view: View) {
    if (view is EditText) view.gravity = Gravity.CENTER
    if (view is ViewGroup) for (i in 0 until view.childCount) centerFields(view.getChildAt(i))
}

/** A sentence ends with a full stop, question or exclamation mark; names and labels do not. */
fun isSentence(text: CharSequence?): Boolean =
    text?.trim()?.lastOrNull()?.let { it in ".?!\u3002\uFF1F\uFF01" } ?: false
