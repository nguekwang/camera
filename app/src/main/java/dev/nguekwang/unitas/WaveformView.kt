package dev.nguekwang.unitas

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat

/**
 * The live sound level of a recording, drawn as vertical bars that move from
 * right to left: the newest level is on the right. Quiet moments are drawn as
 * small dots instead of bars.
 */
class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    // Whole pixels, so that the sides of the bars fall on pixel edges and are not
    // blended with the background into colors outside the three.
    private val barWidth = Math.round(BAR_WIDTH_DP * density).toFloat()
    private val step = Math.round((BAR_WIDTH_DP + BAR_GAP_DP) * density).toFloat()
    private val levels = FloatArray(MAX_LEVELS)
    private var count = 0
    private var next = 0

    private val loud = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.gray_dark)
        strokeWidth = barWidth
        strokeCap = Paint.Cap.ROUND
    }
    private val quiet = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.gray_dark)
        strokeWidth = barWidth
        strokeCap = Paint.Cap.ROUND
    }

    /** Adds one level, from 0 (silence) to 1 (loudest). */
    fun add(level: Float) {
        levels[next] = level.coerceIn(0f, 1f)
        next = (next + 1) % MAX_LEVELS
        if (count < MAX_LEVELS) count++
        invalidate()
    }

    fun clear() {
        count = 0
        next = 0
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val mid = height / 2f
        val maxHalf = height * MAX_HEIGHT / 2f
        var x = (width - paddingEnd - step).toInt() + barWidth / 2f
        var i = 0
        while (i < count && x > paddingStart) {
            val level = levels[(next - 1 - i + MAX_LEVELS) % MAX_LEVELS]
            if (level < QUIET) {
                canvas.drawPoint(x, mid, quiet)
            } else {
                val half = maxOf(barWidth, level * maxHalf)
                canvas.drawLine(x, mid - half, x, mid + half, loud)
            }
            x -= step
            i++
        }
    }

    companion object {
        private const val BAR_WIDTH_DP = 5f
        private const val BAR_GAP_DP = 5f
        private const val MAX_LEVELS = 400

        /** Bars use at most this share of the view's height. */
        private const val MAX_HEIGHT = 0.6f

        /** Levels below this are drawn as dots. */
        private const val QUIET = 0.08f

        /** Turns a MediaRecorder amplitude (0 to 32767) into a level, on a 50 dB scale. */
        fun level(amplitude: Int): Float {
            if (amplitude <= 0) return 0f
            val db = 20 * kotlin.math.log10(amplitude / 32767f)
            return ((db + 50f) / 50f).coerceIn(0f, 1f)
        }
    }
}
