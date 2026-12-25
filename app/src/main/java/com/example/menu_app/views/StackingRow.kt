package com.example.menu_app.views

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import androidx.core.view.children
import androidx.core.view.isGone
import com.example.menu_app.R

/**
 * A horizontal row that places its children below each other when they do not fit side by side,
 * for example with a large font or display size. This keeps prices, order numbers and button
 * labels in one piece.
 */
class StackingRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    /** The layout values from the XML, restored whenever the children fit again. */
    private class Original(params: LayoutParams) {
        val width = params.width
        val height = params.height
        val weight = params.weight
        val marginStart = params.marginStart
        val topMargin = params.topMargin
    }

    private val originals = mutableMapOf<View, Original>()
    private val stackedGap = resources.getDimensionPixelSize(R.dimen.space_sm)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val limited = MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED
        val available = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        val needed = neededWidth()
        arrange(stacked = limited && needed > available)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /** The width at which no child has to wrap. Weighted children share their space equally. */
    private fun neededWidth(): Int {
        var fixed = 0
        var widestWeighted = 0
        var weightedCount = 0
        val any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)

        children.filterNot { it.isGone }.forEach { child ->
            val params = child.layoutParams as LayoutParams
            val original = originals.getOrPut(child) { Original(params) }
            fixed += original.marginStart + params.marginEnd

            // A text can change without asking for a new layout; its remembered width is then outdated.
            child.forceLayout()
            if (original.weight > 0f) {
                child.measure(any, any)
                weightedCount++
                widestWeighted = maxOf(widestWeighted, child.measuredWidth)
            } else if (original.width > 0) {
                fixed += original.width
            } else {
                child.measure(any, any)
                fixed += child.measuredWidth
            }
        }
        return fixed + weightedCount * widestWeighted
    }

    private fun arrange(stacked: Boolean) {
        val wanted = if (stacked) VERTICAL else HORIZONTAL
        if (orientation != wanted) orientation = wanted

        var first = true
        children.filterNot { it.isGone }.forEach { child ->
            val original = originals.getValue(child)
            val params = child.layoutParams as LayoutParams
            val fillsRow = original.weight > 0f

            params.width = if (stacked && fillsRow) LayoutParams.MATCH_PARENT else original.width
            params.height = if (stacked && original.height == LayoutParams.MATCH_PARENT) {
                LayoutParams.WRAP_CONTENT
            } else original.height
            params.weight = if (stacked) 0f else original.weight
            params.marginStart = if (stacked) 0 else original.marginStart
            params.topMargin = if (stacked && !first) stackedGap else original.topMargin
            params.resolveLayoutDirection(layoutDirection)
            first = false
        }
    }
}
