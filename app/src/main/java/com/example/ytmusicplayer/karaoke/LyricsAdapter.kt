package com.example.ytmusicplayer.karaoke

import android.graphics.Color
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import com.example.ytmusicplayer.R
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

internal class LyricsAdapter(
    private val list: RecyclerView,
    private val seek: (Long) -> Unit
) : RecyclerView.Adapter<LyricsAdapter.Row>() {
    class Row(val label: TextView) : RecyclerView.ViewHolder(label)

    private val layout = LinearLayoutManager(list.context)
    private val accent = list.context.getColor(R.color.mint)
    private val muted = list.context.getColor(R.color.muted)
    private var lines = emptyList<List<Cue>>()
    private var current = -1
    private var word = -1
    var activeSize = list.context.getSharedPreferences("karaoke", 0).getInt("size", 28)
        set(value) {
            field = value
            notifyItemRangeChanged(0, itemCount)
            list.post { follow() }
        }
    var onBrowse: (Boolean) -> Unit = {}
    private var browsing = false
        set(value) {
            field = value
            onBrowse(value)
        }
    private var followAfter = 0L
    private var rowHeight = (48 * list.resources.displayMetrics.density).toInt()

    init {
        list.layoutManager = layout
        list.itemAnimator = null
        list.adapter = this
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val height = (list.height / 5).coerceIn((48 * list.resources.displayMetrics.density).toInt(), (72 * list.resources.displayMetrics.density).toInt())
            val edge = ((list.height - height) / 2).coerceAtLeast(0)
            if (height != rowHeight || list.paddingTop != edge) {
                list.setPadding(0, edge, 0, edge)
                rowHeight = height
                // Request another layout after RecyclerView finishes its current pass.
                list.post {
                    notifyItemRangeChanged(0, itemCount)
                    if (!browsing) center(false)
                }
            }
        }
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(view: RecyclerView, state: Int) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) browsing = true
                if (browsing && state == RecyclerView.SCROLL_STATE_IDLE) {
                    followAfter = SystemClock.uptimeMillis() + 4000
                }
            }
        })
    }

    fun submit(value: List<List<Cue>>) {
        list.stopScroll()
        browsing = false
        current = -1
        word = -1
        val oldSize = itemCount
        lines = value
        notifyItemRangeRemoved(0, oldSize)
        notifyItemRangeInserted(0, itemCount)
    }

    fun follow() {
        browsing = false
        center(false)
    }

    fun update(ms: Long, playing: Boolean) {
        if (lines.isEmpty()) return
        val line = lines.lineAt(ms)
        val active = lines.getOrNull(line)?.activeAt(ms) ?: -1
        val previous = current
        if (previous != line || active != word) {
            current = line
            word = active
            if (previous >= 0 && previous != line) notifyItemChanged(previous)
            if (line >= 0) notifyItemChanged(line)
        }
        val resume = browsing && playing && list.scrollState == RecyclerView.SCROLL_STATE_IDLE &&
            SystemClock.uptimeMillis() >= followAfter
        if (resume) browsing = false
        if (!browsing && (line != previous || resume)) {
            // The active type size can change wrapping. Center after remeasuring the new row.
            list.postOnAnimation {
                if (!browsing && line == current) center(previous >= 0)
            }
        }
    }

    private fun center(animate: Boolean) {
        if (list.height == 0) return
        if (current < 0) {
            layout.scrollToPositionWithOffset(0, 0)
            return
        }
        val row = layout.findViewByPosition(current)
        val target = ((list.height - (row?.height ?: rowHeight)) / 2).coerceAtLeast(0)
        if (animate && android.animation.ValueAnimator.areAnimatorsEnabled() && row != null) {
            list.smoothScrollBy(0, row.top - target)
        }
        else layout.scrollToPositionWithOffset(current, target - list.paddingTop)
    }

    override fun getItemCount() = lines.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Row(TextView(parent.context).apply {
        layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        gravity = Gravity.CENTER

        includeFontPadding = false
        isFocusable = true
    })

    override fun onBindViewHolder(holder: Row, position: Int) {
        val line = lines[position]
        val selected = position == current
        val text = SpannableStringBuilder()
        line.forEachIndexed { i, cue ->
            val start = text.length
            text.append(if (i == 0) cue.text.trimStart() else cue.text)
            if (selected && (line.size == 1 || i <= word)) {
                text.setSpan(ForegroundColorSpan(accent), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        holder.label.apply {
            minimumHeight = rowHeight
            isSelected = selected
            textSize = if (selected) activeSize.toFloat() else 18f
            setTypeface(null, if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            setTextColor(if (selected) Color.WHITE else muted)
            setText(text)
            setOnClickListener {
                browsing = false
                seek(line.first().ms)
                if (current == position) center(true)
            }
        }
    }
}
