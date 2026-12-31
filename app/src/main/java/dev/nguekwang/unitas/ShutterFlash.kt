package dev.nguekwang.unitas

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.content.ContextCompat

/**
 * The whole screen lights up white (#F3F3F3) for a moment when a photo or snap is
 * taken, so it is clear the picture was taken. No sound and no vibration.
 */
class ShutterFlash(activity: Activity) {
    val view: View = View(activity).apply {
        setBackgroundColor(ContextCompat.getColor(activity, R.color.gray_light))
        visibility = View.GONE
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        // On top of everything in the window: preview, buttons and the strip of modes.
        activity.findViewById<FrameLayout>(android.R.id.content).addView(
            view,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        view.quiet()
    }

    fun fire() {
        view.animate().cancel()
        view.alpha = 1f
        view.visibility = View.VISIBLE
        view.animate()
            .alpha(0f)
            .setStartDelay(HOLD_MS)
            .setDuration(FADE_MS)
            .withEndAction { view.visibility = View.GONE }
            .start()
    }

    companion object {
        /** How long the screen stays fully white before it fades. */
        const val HOLD_MS = 60L

        /** How long the white takes to fade back to the camera screen. */
        const val FADE_MS = 180L
    }
}
