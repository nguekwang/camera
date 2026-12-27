package dev.nguekwang.camera

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat

/**
 * A two-way switch drawn as a pill with a round knob: the snap mark on the left,
 * the folder mark on the right. The knob sits on the chosen side, and a tap
 * anywhere moves it to the other side.
 */
class SaveToggle @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /** Called after a tap changed the side, with true for snap. */
    var onChanged: ((Boolean) -> Unit)? = null

    var snap = false
        private set

    /** 0 with the knob on the left (snap), 1 on the right (save). */
    private var knob = 1f
    private var animator: ValueAnimator? = null
    private val density = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.toggle_track) }
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.toggle_thumb) }
    private val onThumb = ContextCompat.getColor(context, R.color.toggle_icon_on)
    private val offThumb = ContextCompat.getColor(context, R.color.toggle_icon_off)
    private val snapIcon = icon(R.drawable.ic_mode_snap)
    private val saveIcon = icon(R.drawable.ic_save_folder)
    private val rect = RectF()

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            if (!isEnabled) return@setOnClickListener
            set(!snap, animate = true)
            onChanged?.invoke(snap)
        }
        describe()
    }

    fun set(snap: Boolean, animate: Boolean = false) {
        this.snap = snap
        val to = if (snap) 0f else 1f
        animator?.cancel()
        if (animate) {
            animator = ValueAnimator.ofFloat(knob, to).apply {
                duration = 180
                addUpdateListener { knob = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            knob = to
            invalidate()
        }
        describe()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else 0.4f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize((WIDTH_DP * density).toInt(), widthMeasureSpec),
            resolveSize((HEIGHT_DP * density).toInt(), heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, h / 2, h / 2, track)
        val inset = INSET_DP * density
        val radius = h / 2 - inset
        val leftX = h / 2
        val rightX = w - h / 2
        val knobX = leftX + (rightX - leftX) * knob
        canvas.drawCircle(knobX, h / 2, radius, thumb)
        drawIcon(canvas, snapIcon, leftX, h / 2, if (knob < 0.5f) onThumb else offThumb)
        drawIcon(canvas, saveIcon, rightX, h / 2, if (knob >= 0.5f) onThumb else offThumb)
    }

    private fun drawIcon(canvas: Canvas, icon: android.graphics.drawable.Drawable, cx: Float, cy: Float, color: Int) {
        val half = (ICON_DP * density / 2).toInt()
        icon.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
        DrawableCompat.setTint(icon, color)
        icon.draw(canvas)
    }

    private fun icon(id: Int) = DrawableCompat.wrap(ContextCompat.getDrawable(context, id)!!.mutate())

    private fun describe() {
        contentDescription = context.getString(if (snap) R.string.toggle_snap else R.string.toggle_save)
    }

    private companion object {
        const val WIDTH_DP = 104
        const val HEIGHT_DP = 52
        const val INSET_DP = 3
        const val ICON_DP = 24
    }
}
