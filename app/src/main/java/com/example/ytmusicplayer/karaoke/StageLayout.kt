package com.example.ytmusicplayer.karaoke

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout

/** Give lyrics the remaining height, or the left pane in a wide window. */
class StageLayout(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val wide = width > height && width >= 540 * resources.displayMetrics.density
        orientation = if (wide) HORIZONTAL else VERTICAL
        val stage = getChildAt(0).layoutParams as LayoutParams
        val panel = getChildAt(1).layoutParams as LayoutParams
        stage.width = if (wide) 0 else LayoutParams.MATCH_PARENT
        stage.height = if (wide) LayoutParams.MATCH_PARENT else 0
        panel.width = if (wide) (width * .46f).toInt() else LayoutParams.MATCH_PARENT
        panel.height = if (wide) LayoutParams.MATCH_PARENT else LayoutParams.WRAP_CONTENT
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val minimum = if (resources.configuration.fontScale > 1.35f) height / 2 else height / 3
        if (!wide && getChildAt(0).measuredHeight < minimum) {
            panel.height = height - minimum
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }
}
