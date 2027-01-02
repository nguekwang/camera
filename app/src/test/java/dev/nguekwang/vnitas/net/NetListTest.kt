package dev.nguekwang.vnitas.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class NetListTest {
    private val uc = "UCBR8-60-B28hp2BmDPdntcQ"

    @Test
    fun channelsAreReadInEveryForm() {
        fun page(typed: String) = NetSource.of(typed)?.also { assertTrue(it.isChannel) }?.page
        for (t in listOf("@YouTube", " @YouTube ", "https://www.youtube.com/@YouTube", "https://m.youtube.com/@YouTube/videos?x=1", "youtube.com/@YouTube")) {
            assertEquals(t, "https://www.youtube.com/@YouTube", page(t))
        }
        for (t in listOf(uc, "https://www.youtube.com/channel/$uc", "https://www.youtube.com/channel/$uc/featured")) {
            assertEquals(t, "https://www.youtube.com/channel/$uc", page(t))
            assertEquals(t, uc, NetSource.of(t)!!.channelId)
        }
        assertEquals("https://www.youtube.com/user/jawed", page("https://www.youtube.com/user/jawed"))
    }

    @Test
    fun otherPagesStayAsTheyAre() {
        for (t in listOf("https://vimeo.com/channels/staffpicks", "https://www.youtube.com/playlist?list=PL1", "https://youtu.be/jNQXAC9IVRw")) {
            val s = NetSource.of(t)!!
            assertFalse(s.isChannel)
            assertEquals(t, s.uploads)
            assertEquals(t, !t.contains("vimeo"), s.unknown)
        }
        for (t in listOf("", "YouTube", "UC123", "@a b", "--exec=rm", "file:///etc/passwd", "https://")) assertNull(t, NetSource.of(t))
    }

    @Test
    fun youtubeMusicIsReadFromYoutube() {
        val artist = NetSource.of("https://music.youtube.com/channel/$uc?si=x")!!
        assertEquals(uc, artist.channelId)
        assertTrue(artist.isChannel)
        for (rest in listOf("playlist?list=OLAK5uy_nZZjkBu_E4olFSb5Ey-fQ-4a0ZCqJICdQ&si=x", "watch?v=IluRBvnYMoY")) {
            val s = NetSource.of("https://music.youtube.com/$rest")!!
            assertFalse(s.isChannel)
            assertEquals("https://www.youtube.com/$rest", s.uploads)
            val album = s.copy(title = "An Album")
            assertFalse(album.unknown)
            assertEquals("An Album", album.name)
            assertEquals(album, NetSource.ofLine(album.line()))
        }
    }

    @Test
    fun theChannelIdIsFoundKeptAndUsed() {
        val found = NetJson.about("""noise
            |{"_type":"playlist","channel_id":"$uc","uploader_id":"@YouTube","entries":[]}""".trimMargin(), true)
        assertEquals(uc to "@YouTube", found)
        assertEquals(null to "Some One", NetJson.about("""{"channel_id":"12","uploader_id":"someone","channel":"Some One"}""", true))
        assertEquals(null to "Album", NetJson.about("""{"channel_id":null,"title":"Album"}""", false))
        assertEquals(null to null, NetJson.about("null", true))

        val typed = NetSource.of("https://www.youtube.com/c/YouTube")!!
        assertTrue(typed.unknown)
        val known = typed.copy(channelId = uc, title = "@YouTube")
        assertFalse(known.unknown)
        assertEquals("@YouTube", known.name)
        assertEquals("https://www.youtube.com/playlist?list=UU${uc.drop(2)}", known.uploads)
        assertEquals("https://www.youtube.com/channel/$uc/shorts", known.tab(NetKind.SHORT))
        for (s in listOf(typed, known, NetSource.of(uc)!!)) assertEquals(s, NetSource.ofLine(s.line()))
        // What 0.85 test builds wrote before there were IDs.
        assertEquals(NetSource.of("@YouTube"), NetSource.ofLine("@YouTube"))
    }

    private fun item(id: String, title: String, seconds: Long? = 200, day: String? = "2026-12-19", views: Long? = 10) =
        NetItem(id, "u", title, "c", seconds, day?.let { Instant.parse("${it}T12:00:00Z").toEpochMilli() }, views)

    private val items = listOf(
        item("a", "Song (Official Video)", 200, "2026-12-19", 500),
        item("b", "Song (Live)", 4000, "2026-12-01", 9000),
        item("c", "C++ talk", 30, "2025-03-01", 20),
        item("d", "Unknown", null, null, null),
    )

    private fun ids(f: NetFilter, sort: NetSort = NetSort.DATE) = f.apply(items, sort, ZoneOffset.UTC).joinToString("") { it.id }

    @Test
    fun filters() {
        assertEquals("abcd", ids(NetFilter()))
        assertEquals("ab", ids(NetFilter(include = "official|live")))
        assertEquals("a", ids(NetFilter(include = "^song", exclude = "live\\)$")))
        assertEquals("c", ids(NetFilter(include = "c++", regex = false)))
        assertEquals("a", ids(NetFilter(minutesFrom = "1.5", minutesTo = "5")))
        assertEquals("ab", ids(NetFilter(dayFrom = "2026-12-01", dayTo = "2026-12-19")))
        assertEquals("ab", ids(NetFilter(dayTo = "2026-12", dayFrom = "2026")))
        assertEquals("b", ids(NetFilter(viewsFrom = "1000")))
        assertEquals("bacd", ids(NetFilter(), NetSort.VIEWS))
        val mixed = items.mapIndexed { n, i -> i.copy(kind = NetKind.entries[n % 3]) }
        assertEquals("bc", NetFilter(kinds = setOf(NetKind.SHORT, NetKind.LIVE)).apply(mixed, NetSort.DATE).joinToString("") { it.id })
    }

    @Test
    fun anUnreadablePatternPicksNothing() {
        val f = NetFilter(include = "(")
        assertFalse(f.validInclude())
        assertEquals("", ids(f))
        assertEquals("", ids(NetFilter(exclude = "[")))
        assertTrue(f.copy(regex = false).validInclude())
    }

    @Test
    fun listOfYtDlpIsRead() {
        val out = """
            noise
            {"id":"x1","title":"One","webpage_url":"https://www.youtube.com/watch?v=x1","duration":1116.0,"timestamp":1797638400,"view_count":5,"playlist_channel":"Ch","thumbnails":[{"url":"t360","width":360},{"url":"t720","width":720}]}
            {"id":"x2","title":"Now","webpage_url":"u","live_status":"is_live"}
            {"id":"x3","title":"Short","url":"https://www.youtube.com/watch?v=x3","duration":null}
        """.trimIndent()
        val got = NetJson.items(out, "@src")
        assertEquals(listOf("x1", "x3"), got.map { it.id })
        assertEquals(NetItem("x1", "https://www.youtube.com/watch?v=x1", "One", "Ch", 1116, 1797638400000, 5, "t360"), got[0])
        assertEquals("@src", got[1].channel)
        assertNull(got[1].seconds)
    }

    @Test
    fun otherSitesAreReadEntryByEntry() {
        val page = "https://example.com/page.html"
        val two = NetJson.items("""
            {"id":"page-1","title":"My page (1)","webpage_url":"$page","playlist_index":1}
            {"id":"page-2","title":"My page (2)","webpage_url":"$page","playlist_index":2}
            {"id":"b","title":"b","webpage_url":"https://example.com/b","playlist_index":3}
        """.trimIndent(), "s")
        assertEquals(listOf(1, 2, 0), two.map { it.part })
        // The same file name on two sites is not the same thing.
        fun id(site: String) = NetJson.items("""{"id":"a","title":"a","webpage_url":"https://$site/a.mp3"}""", "s").single().id
        assertTrue(id("one.com") != id("two.com"))

        assertEquals("https://vimeo.com/76979871", NetSource.of("vimeo.com/76979871")!!.uploads)
        for (name in listOf("AC/DC", "Mr. Big", "will.i.am", "a.b c/d")) assertNull(name, NetSource.of(name))
        val s = NetSource.of("https://example.com/a.mp3")!!
        assertEquals("" to "example.com", s.about to s.copy(title = "a").about)
    }

    @Test
    fun whatASearchFindsIsReadyToAdd() {
        val out = """
            {"id":"$uc","title":"You Tube","webpage_url":"https://www.youtube.com/channel/$uc","channel":"You Tube","channel_id":"$uc","uploader_id":"@YouTube","thumbnails":[{"url":"//yt3.ggpht.com/a","width":176}]}
            {"id":"UC${"x".repeat(22)}","title":"Band - Topic","webpage_url":"https://www.youtube.com/channel/UC${"x".repeat(22)}","channel":"Band - Topic","channel_id":"UC${"x".repeat(22)}"}
            {"id":"v1","title":"Song","webpage_url":"https://www.youtube.com/watch?v=v1","channel":"Band","channel_id":"$uc"}
            {"id":"v2","title":"On air","webpage_url":"https://www.youtube.com/watch?v=v2","live_status":"is_live"}
            {"id":"PL1","title":"Best of","webpage_url":"https://www.youtube.com/playlist?list=PL1"}
        """.trimIndent()
        val got = NetJson.found(out)
        assertEquals(listOf("@YouTube", "Song", "Best of"), got.map { it.source.name })
        assertEquals(listOf("You Tube", "Band", ""), got.map { it.by })
        assertEquals(listOf(true, false, false), got.map { it.source.isChannel })
        assertEquals("https://yt3.ggpht.com/a", got[0].thumb)
        // Nothing is left to look up, and the same channel typed by its handle is known as the same.
        assertTrue(got.none { it.source.unknown })
        assertEquals(NetSource.of("@YouTube")!!.copy(channelId = uc).same, got[0].source.same)
    }

    @Test
    fun theReasonIsYtDlpsLastError() {
        assertEquals("[youtube] x: Private video", YtDlp.reason("WARNING: a\nERROR: [youtube] x: Private video; please report this\n"))
        assertEquals("yt-dlp stopped", YtDlp.reason(""))
    }
}
