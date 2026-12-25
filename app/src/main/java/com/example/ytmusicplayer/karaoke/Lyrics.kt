package com.example.ytmusicplayer.karaoke

data class Cue(val ms: Long, val text: String)

internal fun timedWords(
    tokens: Array<String>, times: FloatArray, duration: Long, simplified: Map<String, String>
): List<Cue> {
    val result = mutableListOf<Cue>()
    var continuing = false
    fun time(i: Int) = times.getOrNull(i)?.let { (it * 1000).toLong().coerceIn(0, duration) }
        ?: (duration * i / tokens.size)
    tokens.forEachIndexed { index, token ->
        if (token.startsWith("<") || token.isEmpty()) return@forEachIndexed
        val raw = token.replace('▁', ' ')
        val points = raw.trim().codePoints().toArray()
        val start = time(index)
        val span = minOf(1800L, if (index == tokens.lastIndex) duration - start else time(index + 1) - start)
        if (raw.startsWith(" ")) continuing = false
        points.forEachIndexed { j, cp ->
            val symbol = String(Character.toChars(cp))
            val han = Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN
            val word = !han && (Character.isLetterOrDigit(cp) || symbol == "'")
            val text = simplified[symbol] ?: symbol
            if (!han && (continuing || !word) && result.isNotEmpty()) {
                val last = result.last()
                result[result.lastIndex] = last.copy(text = last.text + text)
            } else {
                val prefix = if (word && result.isNotEmpty()) " " else ""
                result.add(Cue(start + span.coerceAtLeast(0) * j / points.size, prefix + text))
            }
            continuing = word
        }
    }
    return result
}

internal fun linesFor(cues: List<Cue>): List<List<Cue>> {
    val lines = mutableListOf<MutableList<Cue>>()
    var width = 0
    for (cue in cues.filter { it.ms >= 0 && it.text.isNotBlank() }.sortedBy { it.ms }) {
        val size = cue.text.sumOf { if (it.code > 255) 2L else 1L }.toInt()
        val last = lines.lastOrNull()?.last()
        if (last == null || width + size > 24 || cue.ms - last.ms > 1100 ||
            last.text.last() in "。？！!?") {
            lines.add(mutableListOf())
            width = 0
        }
        lines.last().add(cue)
        width += size
    }
    // Balance overflows so a short ending is sung with its preceding words.
    for (i in 1 until lines.size) {
        val previous = lines[i - 1]
        val next = lines[i]
        if (next.first().ms - previous.last().ms > 1100 || previous.last().text.last() in "。？！!?") continue
        if (next.size <= 2 && previous.size >= 5) {
            val split = (previous.size / 2..previous.size - 2).maxBy { previous[it].ms - previous[it - 1].ms }
            val tail = previous.subList(split, previous.size)
            next.addAll(0, tail)
            tail.clear()
        }
    }
    return lines
}

internal fun List<Cue>.activeAt(ms: Long): Int {
    val index = indexOfLast { it.ms <= ms }
    return if (index >= 0 && ms - this[index].ms < 1800) index else -1
}


/** Upper bound includes all cues sharing the boundary, with no selection during the intro. */
internal fun List<List<Cue>>.lineAt(ms: Long): Int {
    var lo = 0
    var hi = size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (this[mid].first().ms <= ms) lo = mid + 1 else hi = mid
    }
    return lo - 1
}
