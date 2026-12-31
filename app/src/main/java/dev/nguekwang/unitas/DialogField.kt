package dev.nguekwang.unitas

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog

/**
 * A text box for a View dialog, drawn like the Compose dialogs' OutlinedTextField: an outlined,
 * round-cornered box with [hint] inside, so it is clear where to type. Put [frame] in the dialog
 * with setView and read [input].
 */
class DialogField(context: Context, hint: CharSequence) {
    val input: EditText = EditText(context).apply {
        setSingleLine(true)
        setBackgroundResource(R.drawable.text_field)
        this.hint = hint
        contentDescription = hint
    }

    val frame: View = FrameLayout(context).apply {
        val side = (24 * context.resources.displayMetrics.density).toInt()
        setPadding(side, 0, side, 0)
        addView(input, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /**
     * Shows OK only while [valid] holds for the typed text, like the Compose dialogs' OkButton: an
     * empty name cannot be sent, so no warning is needed. OK keeps its place while hidden, so the
     * cancel button does not move. Opens the keyboard on the box.
     */
    fun attach(dialog: AlertDialog, valid: (String) -> Boolean) {
        val ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        fun update() { ok?.visibility = if (valid(input.text.toString())) View.VISIBLE else View.INVISIBLE }
        update()
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = update()
        })
        input.requestFocus()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    }
}
