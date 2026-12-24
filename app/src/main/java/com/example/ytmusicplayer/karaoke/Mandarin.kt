package com.example.ytmusicplayer.karaoke

/** Convert Paraformer's trailing BPE markers to the word starts used by timedWords. */
internal fun paraformerTokens(tokens: Array<String>): Array<String> = Array(tokens.size) { i ->
    val token = tokens[i].removeSuffix("@@")
    val startsWord = token.isNotEmpty() && (token[0] in 'A'..'Z' || token[0] in 'a'..'z')
    if (startsWord && (i == 0 || !tokens[i - 1].endsWith("@@"))) " $token" else token
}

/** Keep the timed first pass when the second pass drops a substantial part of a window. */
internal fun chooseMandarin(first: List<Cue>, second: List<Cue>, automatic: Boolean): List<Cue> {
    if (second.isEmpty() || second.zipWithNext().any { (a, b) -> a.ms > b.ms }) return first
    if (!automatic || first.isEmpty()) return second
    if (second.size * 4 < first.size * 3 || second.size > first.size * 2 + 4) return first
    if (second.first().ms > first.first().ms + 1500 || second.last().ms + 1500 < first.last().ms) return first
    return second
}
