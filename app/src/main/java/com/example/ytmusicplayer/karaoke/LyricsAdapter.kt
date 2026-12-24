package com.example.ytmusicplayer.karaoke

import android.graphics.Color
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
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
    private val accent = Color.parseColor("#65E6CC")
    private val muted = Color.parseColor("#ABBDC6")
    private var lines = emptyList<List<Cue>>()
    private var current = -1
    private var word = -1
    private var browsing = false
    private var followAfter = 0L
    private var rowHeight = (48 * list.resources.displayMetrics.density).toInt()

    init {
        list.layoutManager = layout
        list.itemAnimator = null
        list.adapter = this
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val height = (list.height / 5).coerceIn(1, (72 * list.resources.displayMetrics.density).toInt())
            if (height != rowHeight) {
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
        val line = lines.indexOfLast { it.first().ms <= ms }.coerceAtLeast(0)
        val active = lines[line].activeAt(ms)
        val previous = current
        if (previous != line || active != word) {
            current = line
            word = active
            if (previous >= 0 && previous != line) notifyItemChanged(previous)
            notifyItemChanged(line)
        }
        val resume = browsing && playing && list.scrollState == RecyclerView.SCROLL_STATE_IDLE &&
            SystemClock.uptimeMillis() >= followAfter
        if (resume) browsing = false
        if (!browsing && (line != previous || resume)) center(previous >= 0)
    }

    private fun center(animate: Boolean) {
        if (current < 0 || list.height == 0) return
        val target = (list.height - rowHeight) / 2
        val row = layout.findViewByPosition(current)
        if (animate && row != null) list.smoothScrollBy(0, row.top - target)
        else layout.scrollToPositionWithOffset(current, target)
    }

    override fun getItemCount() = lines.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Row(TextView(parent.context).apply {
        layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight)
        gravity = Gravity.CENTER
        maxLines = 2
        includeFontPadding = false
        setTypeface(typeface, android.graphics.Typeface.BOLD)
    })

    override fun onBindViewHolder(holder: Row, position: Int) {
        val line = lines[position]
        val selected = position == current
        val text = SpannableStringBuilder()
        line.forEachIndexed { i, cue ->
            val start = text.length
            text.append(if (i == 0) cue.text.trimStart() else cue.text)
            if (selected && i == word) {
                text.setSpan(ForegroundColorSpan(accent), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        holder.label.apply {
            if (layoutParams.height != rowHeight) {
                layoutParams = layoutParams.apply { height = rowHeight }
            }
            setAutoSizeTextTypeUniformWithConfiguration(10, if (selected) 25 else 19, 1, TypedValue.COMPLEX_UNIT_SP)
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
