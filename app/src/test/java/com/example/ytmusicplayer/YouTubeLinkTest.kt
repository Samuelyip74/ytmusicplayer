package com.example.ytmusicplayer

import com.example.ytmusicplayer.ui.search.YouTubeLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLinkTest {
    @Test fun extractsVideoIdFromSharedText() {
        val id = "aBcd_123-45"
        listOf(
            "Watch this!\nhttps://youtu.be/$id?si=test",
            "https://music.youtube.com/watch?list=RD123&v=$id&t=30",
            "https://www.youtube.com/shorts/$id.",
            "youtube.com/live/$id?feature=share",
            "https://m.youtube.com/embed/$id"
        ).forEach { assertEquals(it, id, YouTubeLink.findVideoId(it)) }
    }

    @Test fun keepsTextSearchSeparate() {
        assertNull(YouTubeLink.findVideoId("music for studying"))
        assertNull(YouTubeLink.findVideoId("https://notyoutube.com/watch?v=aBcd_123-45"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsIncompleteLinks() {
        YouTubeLink.findVideoId("https://youtu.be/short")
    }
}
