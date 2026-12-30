package dev.nguekwang.camera

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.content.ContextCompat

/**
 * A row of mode icons that scrolls sideways. The icon in the middle is the
 * selected one: a swipe moves to the next or previous icon, a tap on an icon
 * selects it, and the selected icon sits on a rounded band. The strip has a
 * dark gray frame (set in the layout), and the icons are cut off at its edge.
 */
class ModeStrip @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : HorizontalScrollView(context, attrs) {

    class Item(val icon: Int, val label: Int)

    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val icons = mutableListOf<ImageView>()
    private val density = resources.displayMetrics.density
    // Each icon is the size of the shared pill, so the selected one sits on a
    // pill as large as the toggle and the buttons.
    private val itemWidth = resources.getDimensionPixelSize(R.dimen.pill_width)
    private val itemHeight = resources.getDimensionPixelSize(R.dimen.pill_height)
    private val itemGap = (ITEM_GAP_DP * density).toInt()
    private var flung = false

    /** Called with the index of the newly selected icon. */
    var onSelected: ((Int) -> Unit)? = null

    var selected = 0
        private set

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        // Icons scrolled to the side end at the rounded frame instead of crossing it.
        clipToOutline = true
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    fun setItems(items: List<Item>, initial: Int) {
        row.removeAllViews()
        icons.clear()
        items.forEachIndexed { index, item ->
            val icon = ImageView(context).apply {
                setImageResource(item.icon)
                contentDescription = context.getString(item.label)
                scaleType = ImageView.ScaleType.CENTER
                setOnClickListener { if (isEnabled) select(index, animate = true) }
            }
            row.addView(icon, LinearLayout.LayoutParams(itemWidth, itemHeight).apply {
                marginStart = itemGap / 2
                marginEnd = itemGap / 2
            })
            icons += icon
        }
        selected = initial
        paint()
        post { scrollTo(centerOf(selected), 0) }
    }

    /** Selects an icon without telling [onSelected]. */
    fun show(index: Int) {
        if (index == selected) return
        selected = index
        paint()
        smoothScrollTo(centerOf(index), 0)
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        icons.forEach { it.isEnabled = enabled }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Room on both sides so that the first and the last icon can sit in the middle.
        // It is set before the row is measured: set later (in onSizeChanged), the row
        // kept its old width and was cut off in the middle until the first scroll.
        val side = ((MeasureSpec.getSize(widthMeasureSpec) - itemWidth - itemGap) / 2).coerceAtLeast(0)
        if (row.paddingLeft != side || row.paddingRight != side) row.setPadding(side, 0, side, 0)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        // Keep the selected icon in the middle when the strip gets its size.
        if (changed) scrollTo(centerOf(selected), 0)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean =
        isEnabled && super.onInterceptTouchEvent(ev)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!isEnabled) return false
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) flung = false
        val handled = super.onTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (!flung) select(nearest(), animate = true)
        }
        return handled
    }

    /** A fling moves exactly one icon in its direction. */
    override fun fling(velocityX: Int) {
        flung = true
        val step = if (velocityX > 0) 1 else -1
        // A drag that already passed the next icon keeps that icon.
        val from = nearest()
        val target = if (from != selected) from else (selected + step).coerceIn(0, icons.lastIndex)
        select(target, animate = true)
    }

    private fun select(index: Int, animate: Boolean) {
        if (animate) smoothScrollTo(centerOf(index), 0) else scrollTo(centerOf(index), 0)
        if (index == selected) return
        selected = index
        paint()
        onSelected?.invoke(index)
    }

    private fun paint() {
        icons.forEachIndexed { index, icon ->
            icon.background = if (index == selected)
                ContextCompat.getDrawable(context, R.drawable.pill) else null
        }
    }

    /** The scroll position that puts the icon at [index] in the middle. */
    private fun centerOf(index: Int) = index * (itemWidth + itemGap)

    private fun nearest(): Int {
        if (icons.isEmpty()) return 0
        val step = itemWidth + itemGap
        return ((scrollX + step / 2) / step).coerceIn(0, icons.lastIndex)
    }

    private companion object {
        const val ITEM_GAP_DP = 16
    }
}
