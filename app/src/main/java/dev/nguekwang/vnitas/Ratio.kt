package dev.nguekwang.vnitas

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import androidx.camera.core.AspectRatio

/**
 * The shape of a photo, held upright (the app is portrait only): [width] by [height].
 * [sensor] is the CameraX aspect ratio to capture at, so the crop loses as little as possible.
 */
enum class Ratio(val width: Int, val height: Int, val sensor: Int, val icon: Int, val label: Int) {
    TALL(3, 4, AspectRatio.RATIO_4_3, R.drawable.ic_ratio_3_4, R.string.ratio_3_4),
    WIDE(9, 16, AspectRatio.RATIO_16_9, R.drawable.ic_ratio_9_16, R.string.ratio_9_16),
    SQUARE(1, 1, AspectRatio.RATIO_4_3, R.drawable.ic_ratio_1_1, R.string.ratio_1_1);

    /** The ratio the button switches to next. */
    val next: Ratio get() = entries[(ordinal + 1) % entries.size]

    companion object {
        fun of(name: String?): Ratio = entries.firstOrNull { it.name == name } ?: TALL
    }
}

/**
 * Lays its children out in the largest box of [ratio] that fits, so the preview shows exactly
 * the part of the picture that is saved. The box keeps to the top and, when it is as wide as
 * the frame, touches the left, top and right edges; space is left only below it. A ratio too
 * tall for the frame is centered across. With no ratio the children fill it.
 */
class RatioFrame @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    var ratio: Ratio? = null
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val (bw, bh) = box(w, h, ratio)
        for (i in 0 until childCount) {
            getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(bw, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(bh, MeasureSpec.EXACTLY)
            )
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val w = right - left
        val h = bottom - top
        for (i in 0 until childCount) {
            val child: View = getChildAt(i)
            val x = (w - child.measuredWidth) / 2
            val y = 0
            child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight)
        }
    }

    companion object {
        /** The largest box of [ratio] inside [w] by [h]; the whole area when there is no ratio. */
        fun box(w: Int, h: Int, ratio: Ratio?): Pair<Int, Int> {
            if (ratio == null || w <= 0 || h <= 0) return w to h
            return if (w.toLong() * ratio.height <= h.toLong() * ratio.width) {
                w to (w.toLong() * ratio.height / ratio.width).toInt()
            } else {
                (h.toLong() * ratio.width / ratio.height).toInt() to h
            }
        }
    }
}
