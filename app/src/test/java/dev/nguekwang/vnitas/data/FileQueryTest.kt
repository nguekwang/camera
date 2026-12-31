package dev.nguekwang.vnitas.data

import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.data.db.FileQuery
import dev.nguekwang.vnitas.data.db.SortOrder
import dev.nguekwang.vnitas.data.db.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileQueryTest {
    @Test fun userTextIsOnlyEverABoundArgument() {
        val (sql, args) = FileQuery(text = "x'; DROP TABLE files; --").toSql()
        assertFalse(sql.contains("DROP"))
        assertTrue(args.any { it.toString().contains("DROP") })
    }

    @Test fun likeWildcardsAreEscaped() {
        val (_, args) = FileQuery(text = "100%_off").toSql()
        assertEquals("%100\\%\\_off%", args.first())
    }

    @Test fun eachWordMustMatchSomeField() {
        val (sql, args) = FileQuery(text = "beatles  abbey").toSql()
        assertEquals(2, Regex("name LIKE").findAll(sql).count())
        assertEquals(10, args.size) // 5 fields x 2 words
    }

    @Test fun filtersAndSort() {
        val (sql, args) = FileQuery(
            kinds = setOf(MediaKind.AUDIO, MediaKind.VIDEO), ext = "FLAC", parent = "music/", recursive = true,
            modifiedAfter = 10, minSize = 1, maxSize = 2, sort = SortOrder.LARGEST, limit = 5,
        ).toSql()
        assertTrue(sql.contains("kind IN (?,?)"))
        assertTrue(sql.contains("ext = ?"))
        assertTrue(sql.contains("substr(parent, 1, ?) = ?"))
        assertTrue(sql.contains("ORDER BY size DESC, path LIMIT 5"))
        assertTrue(args.contains("flac"))
        assertTrue(args.contains("music/"))
        assertTrue(sql.contains("name != '.bzEmpty'"))
    }

    @Test fun recentPlayedOrdersByLastPlay() {
        val (sql, _) = FileQuery(source = Source.RECENT_PLAYED).toSql()
        assertTrue(sql.contains("JOIN (SELECT path AS hp, MAX(playedAt) AS lastPlayed FROM history GROUP BY path)"))
        assertTrue(sql.contains("ORDER BY h.lastPlayed DESC"))
    }
}
