package com.example.ytmusicplayer

/** Only remove recognizable publishing labels. Parentheses may be part of the song name. */
data class SongInfo(val artist: String, val title: String) {
    val label: String get() = if (artist.isBlank()) title else "$artist: $title"

    companion object {
        private val whitespace = Regex("""[\s\u00a0　]+""")
        private val promo = Regex(
            """(?i)^(?:獨家首播|独家首播|全球首播|首播|純享(?:版)?|纯享(?:版)?|高清|超清|完整版|官方(?:完整版)?|動態歌詞(?:版|MV)?|动态歌词(?:版|MV)?|歌詞版|歌词版|中字|中英文字幕|(?:official\s*)?(?:music\s*video|lyric[s]?(?:\s*video)?|video|audio|m/?v|visuali[sz]er)|hd|hq|4k|1080p)(?:\s*(?:hd|hq|4k|1080p))?$"""
        )
        private val bracket = Regex("""[\[【(（]([^\]】)）]+)[\]】)）]""")
        private val quoted = Regex("""[《〈「『【]([^》〉」』】]+)[》〉」』】]""")
        private val quoteStart = Regex("""[《〈「『【]""")
        private val inlinePromo = Regex("""(?i)(?<=[》〉」』】])(?:official\s+)?(?:music\s+video|video|mv|audio)$""")
        private val separator = Regex("""\s+[-–—－]\s*|\s*[-–—－]\s+|\s*[：–—－]\s*|:\s+|(?<=[\u3400-\u9fff])-(?=[\u3400-\u9fff])""")
        private val suffix = Regex(
            """(?i)(?:\s+|[|｜/-]\s*)(?:(?:official\s+)?(?:music\s*video|video|audio|lyrics?(?:\s+video)?|m/?v)|official\s+mv|官方(?:完整(?:版)?|高清|音樂錄影帶|音乐录影带|版|MV)+|動態歌詞(?:MV)?|动态歌词(?:MV)?|高清版|完整版|4K|1080p|HD)(?:\s*(?:4k|hd|1080p|mv))*$"""
        )
        private val channelSuffix = Regex("""(?i)(?:\s*-\s*Topic|VEVO|\s+official(?:\s+(?:music|youtube))?(?:\s+channel)?|官方(?:音樂|音乐)?頻道|官方(?:音樂|音乐)?频道)$""")
        private val uploader = Regex("""(?i)^(?:youtube|unknown(?: artist)?|various artists|.*(?:records|recordings|lyrics|music channel|唱片|歌詞頻道|歌词频道))$""")
        private val performance = Regex("""(?:深情)?(?:合唱|演唱|翻唱|獻唱|献唱|演繹|演绎|帶來|带来)$""")
        private val featuring = Regex("""(?i)\s*[\[(]?\b(?:feat\.?|ft\.?|featuring)\s+([^\])]+)[\])]?$""")
        private val alias = Regex("""^([\u3400-\u9fff·]{2,8})\s+[A-Za-z][A-Za-z .'-]*$""")
        private val tags = Regex("""(?:\s+#[^\s#]+)+$""")

        private fun decode(text: String) = text.replace("&amp;", "&").replace("&#39;", "'")
            .replace("&quot;", "\"").replace("&nbsp;", " ").replace(whitespace, " ").trim()

        private fun clean(text: String): String {
            var value = decode(text).replace(tags, "").replace(bracket) {
                if (promo.matches(it.groupValues[1].trim())) " " else it.value
            }.replace(whitespace, " ").trim()
            val sections = value.replace(inlinePromo, "").split('|', '｜').map { it.trim() }
                .filter { it.isNotEmpty() && !promo.matches(it) }
            value = sections.firstOrNull { separator.containsMatchIn(it) || quoted.containsMatchIn(it) }
                ?: sections.firstOrNull() ?: value
            while (true) {
                val shorter = value.replace(suffix, "").trimEnd().removeSuffix(" -").trimEnd()
                if (shorter == value || shorter.isEmpty()) return value
                value = shorter
            }
        }

        private fun artistName(text: String): String {
            val name = text.trim().trimEnd('-', '–', '—', '：', ':', '－').trim()
                .replace(performance, "").trim().replace(channelSuffix, "").trim()
            return alias.matchEntire(name)?.groupValues?.get(1) ?: name
        }

        fun parse(raw: String, channel: String): SongInfo {
            val name = clean(raw).ifBlank { decode(raw).ifBlank { "Unknown Title" } }
            val author = artistName(decode(channel)).takeUnless { uploader.matches(it) }.orEmpty()
            val quote = quoted.find(name)?.takeIf {
                // A quote following an already complete artist/title pair is often a lyric excerpt.
                val before = name.substring(0, it.range.first)
                val split = separator.find(before)
                split == null || before.substring(split.range.last + 1).isBlank()
            }
            val parts = name.split(separator, limit = 2).map { it.trim() }
            var artist = author
            var title = name
            if (quote != null) {
                val prefix = artistName(name.substring(0, quote.range.first))
                val after = name.substring(quote.range.last + 1).trim()
                artist = when {
                    prefix.isNotEmpty() -> prefix
                    after.startsWith("-") || after.startsWith("–") || after.startsWith("—") ->
                        artistName(after.drop(1)).ifBlank { author }
                    else -> author
                }
                title = quote.groupValues[1].trim()
            } else if (parts.size == 2 && parts.none { it.isBlank() }) {
                val reversed = author.isNotEmpty() && artistName(parts[1]).equals(author, true)
                artist = artistName(parts[if (reversed) 1 else 0])
                title = parts[if (reversed) 0 else 1].split(quoteStart, limit = 2).first().trim()
            } else if (author.isNotBlank() && name.startsWith("$author ", ignoreCase = true)) {
                title = name.drop(author.length).trim()
            }
            featuring.find(title)?.takeIf { it.range.first > 0 }?.let {
                artist = listOf(artist, it.groupValues[1].trim()).filter(String::isNotEmpty).joinToString(" feat. ")
                title = title.take(it.range.first).trim()
            }
            return SongInfo(artist, title.ifBlank { name })
        }
    }
}
