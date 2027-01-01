package dev.nguekwang.vnitas

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageButton

/**
 * One button that switches between snap and save, like the play button of a player: its symbol is
 * what a tap turns to (the snap mark while saving to the folder, the folder mark while snapping).
 */
class SaveToggle @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AppCompatImageButton(context, attrs) {

    /** Called after a tap switched, with true for snap. */
    var onChanged: ((Boolean) -> Unit)? = null

    var snap = false
        private set

    init {
        setOnClickListener {
            if (!isEnabled) return@setOnClickListener
            set(!snap)
            onChanged?.invoke(snap)
        }
        set(false)
    }

    fun set(snap: Boolean) {
        this.snap = snap
        setImageResource(if (snap) R.drawable.ic_save_folder else R.drawable.ic_mode_snap)
        contentDescription = context.getString(if (snap) R.string.toggle_snap else R.string.toggle_save)
    }
}
