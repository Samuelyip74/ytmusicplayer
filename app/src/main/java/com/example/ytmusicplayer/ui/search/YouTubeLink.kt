package com.example.ytmusicplayer.ui.search

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal object YouTubeLink {
    private val link = Regex(
        """(?:^|[\s(<\["'])((?:https?://)?(?:[\w-]+\.)*(?:youtube\.com|youtu\.be)/[^\s<>"]*)""",
        RegexOption.IGNORE_CASE
    )
    private val videoId = Regex("[a-zA-Z0-9_-]{11}")

    // Share text can include a title and punctuation around the URL.
    fun findVideoId(text: String): String? {
        val match = link.find(text) ?: return null
        val raw = match.groupValues[1].trimEnd('.', ',', ')', ']', '!', '\'')
        val url = raw.toHttpUrlOrNull() ?: "https://$raw".toHttpUrlOrNull()
        val id = url?.let {
            val path = it.pathSegments
            when {
                it.host == "youtu.be" || it.host.endsWith(".youtu.be") -> path.first()
                path.first() in listOf("embed", "shorts", "live", "v") -> path.getOrNull(1)
                else -> it.queryParameter("v")
            }
        }
        require(id != null && videoId.matches(id)) {
            "Share a YouTube video link with a video ID."
        }
        return id
    }
}
