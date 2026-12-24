package com.example.ytmusicplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class SongInfoTest {
    private fun check(expected: String, raw: String, channel: String = "YouTube") {
        assertEquals(expected, SongInfo.parse(raw, channel).label)
    }

    @Test fun chinesePromotionAndArtistAlias() {
        check("張智霖: 歲月如歌", "獨家首播｜張智霖 Chilam Cheung - 歲月如歌 (Official MV) - 官方完整版")
        check("古巨基: 我愛好愛的女人", "古巨基 Leo Ku《我愛好愛的女人》Official MV")
        check("白月: 转身", "白月 - 转身【动态歌词MV】")
        check("白月: 转身", "白月 - 转身「一段歌词」【动态歌词MV】")
        check("周杰倫: 晴天", "周杰倫 Jay Chou -《晴天》官方MV")
    }

    @Test fun chineseDuetAndProgramNotes() {
        check("张碧晨、张韶涵: 如愿", "【纯享】张碧晨、张韶涵合唱《如愿》超好听 | Sing! Asia")
        check("周杰倫: 晴天", "《晴天》- 周杰倫", "Music Channel")
        check("林俊傑: 江南", "林俊傑【江南】Official Music Video")
    }

    @Test fun englishMetadata() {
        check("A & B: Don't Stop", "A &amp; B – Don&#39;t Stop (Official Music Video) [4K] #music")
        check("Jay-Z feat. Sam: Track", "Jay-Z - Track (feat. Sam) [Official Audio]")
        check("P!nk: Try", "Try (Lyrics)", "P!nkVEVO")
        check("Singer: A Song", "A Song - Singer", "Singer - Topic")
        check("Artist: Song", "Artist: Song (Official Video)")
    }

    @Test fun keepMeaningfulTitleAndVersion() {
        check("A-ha: Take On Me (Acoustic)", "A-ha - Take On Me (Acoustic) [HD]")
        check("AC/DC: T.N.T.", "AC/DC - T.N.T.")
        check("M: 10:30", "10:30", "M - Topic")
        check("Song Without Credits", "Song Without Credits", "YouTube")
        check("Singer: Live Forever", "Live Forever", "Singer - Topic")
    }
}
