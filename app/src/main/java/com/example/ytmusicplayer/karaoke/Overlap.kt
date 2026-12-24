package com.example.ytmusicplayer.karaoke

import kotlin.math.abs

/**
 * Join two decodes at words they agree on. Keep the more central decode
 * between matches, but rescue an omitted phrase if only one heard it.
 */
internal fun mergeWindow(cues: MutableList<Cue>, incoming: List<Cue>, from: Long, previousEnd: Long) {
    if (incoming.isEmpty()) return
    if (cues.isEmpty() || from >= previousEnd) {
        cues.addAll(incoming)
        return
    }
    val tail = cues.subList(cues.indexOfLast { it.ms < from - 450 } + 1, cues.size)
    val left = tail.toList()
    tail.clear()
    val middle = (from + previousEnd) / 2
    var a = 0
    var b = 0
    fun appendGap(untilA: Int, untilB: Int, before: Long) {
        val earlier = left.subList(a, untilA)
        val later = incoming.subList(b, untilB)
        val after = cues.lastOrNull()?.ms ?: -1L
        val options = when {
            earlier.isEmpty() -> later
            later.isEmpty() -> earlier
            earlier.last().ms + 450 < later.first().ms -> earlier + later
            later.last().ms + 450 < earlier.first().ms -> later + earlier
            else -> {
                // Avoid cutting through conflicting words. Prefer a quiet seam.
                val clusters = mutableListOf<Cue>()
                val times = (earlier + later).map { it.ms }.sorted()
                var start = times.first()
                for (i in times.indices) {
                    val end = times[i]
                    if (i < times.lastIndex && times[i + 1] - end < 200) continue
                    val preferred = if ((start + end) / 2 < middle) earlier else later
                    val group = preferred.filter { it.ms in start..end }
                    clusters += group.ifEmpty {
                        (if (preferred === earlier) later else earlier).filter { it.ms in start..end }
                    }
                    if (i < times.lastIndex) start = times[i + 1]
                }
                clusters
            }
        }
        cues.addAll(options.filter { it.ms in (after + 1) until before })
    }
    for (i in left.indices) {
        val word = left[i]
        val j = (b until incoming.size).asSequence()
            .takeWhile { incoming[it].ms <= word.ms + 450 }
            .filter { abs(incoming[it].ms - word.ms) <= 450 &&
                incoming[it].text.trim().equals(word.text.trim(), ignoreCase = true) }
            .minByOrNull { abs(incoming[it].ms - word.ms) } ?: continue
        val match = if (word.ms < middle) word else incoming[j]
        appendGap(i, j, match.ms)
        cues.add(match.copy(ms = maxOf(match.ms, cues.lastOrNull()?.ms ?: 0L)))
        a = i + 1
        b = j + 1
    }
    appendGap(left.size, incoming.size, Long.MAX_VALUE)
}
