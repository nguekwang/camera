package dev.nguekwang.unitas.data.db

import androidx.sqlite.db.SimpleSQLiteQuery
import dev.nguekwang.unitas.core.MediaKind

/** [label] is read out by TalkBack; the screen shows the icon set in ui/common/Icons.kt. */
enum class SortOrder(val label: String, val sql: String) {
    NAME("Name", "name COLLATE NOCASE ASC"),
    NEWEST("Newest first", "modified DESC"),
    OLDEST("Oldest first", "modified ASC"),
    LARGEST("Largest first", "size DESC"),
    SMALLEST("Smallest first", "size ASC"),
}

/** Where the list comes from, besides plain filters. */
enum class Source { ALL, FAVORITES, RECENT_PLAYED, DOWNLOADED }

/**
 * A search or listing over the files table. Built into SQL with bound
 * arguments only (no user text is concatenated into the statement).
 */
data class FileQuery(
    val text: String = "",
    val kinds: Set<MediaKind> = emptySet(),
    val ext: String? = null,
    val parent: String? = null,
    /** match the parent folder and everything below it */
    val recursive: Boolean = false,
    val modifiedAfter: Long? = null,
    val minSize: Long? = null,
    val maxSize: Long? = null,
    val album: String? = null,
    val artist: String? = null,
    val source: Source = Source.ALL,
    val sort: SortOrder = SortOrder.NAME,
    val limit: Int? = null,
    val hideHelperFiles: Boolean = true,
) {
    fun toSql(): Pair<String, List<Any>> {
        val where = ArrayList<String>()
        val args = ArrayList<Any>()
        var from = "files"
        var order = sort.sql
        when (source) {
            Source.ALL -> {}
            Source.FAVORITES -> where += "path IN (SELECT path FROM favorites)"
            Source.DOWNLOADED -> where += "path IN (SELECT path FROM downloads WHERE status = 2)"
            Source.RECENT_PLAYED -> {
                from = "files JOIN (SELECT path AS hp, MAX(playedAt) AS lastPlayed FROM history GROUP BY path) h ON h.hp = files.path"
                order = "h.lastPlayed DESC"
            }
        }
        if (kinds.isNotEmpty()) {
            where += "kind IN (${kinds.joinToString(",") { "?" }})"
            kinds.forEach { args.add(it.code) }
        }
        if (text.isNotBlank()) {
            // Each word must match one of: file name, title, artist, album, folder.
            for (word in text.trim().split(Regex("\\s+")).take(8)) {
                val like = "%" + word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
                where += "(name LIKE ? ESCAPE '\\' OR title LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\' OR album LIKE ? ESCAPE '\\' OR parent LIKE ? ESCAPE '\\')"
                repeat(5) { args += like }
            }
        }
        ext?.let { where += "ext = ?"; args += it.lowercase() }
        parent?.let {
            if (recursive) {
                where += "substr(parent, 1, ?) = ?"
                args += it.length
                args += it
            } else {
                where += "parent = ?"
                args += it
            }
        }
        modifiedAfter?.let { where += "modified >= ?"; args += it }
        minSize?.let { where += "size >= ?"; args += it }
        maxSize?.let { where += "size <= ?"; args += it }
        album?.let { where += "albumKey = ?"; args += it }
        artist?.let { where += "artistKey = ?"; args += it }
        if (hideHelperFiles) where += "name != '.bzEmpty'"
        val sql = buildString {
            append("SELECT files.* FROM ").append(from)
            if (where.isNotEmpty()) append(" WHERE ").append(where.joinToString(" AND "))
            append(" ORDER BY ").append(order).append(", path")
            limit?.let { append(" LIMIT ").append(it) }
        }
        return sql to args
    }

    fun toQuery(): SimpleSQLiteQuery {
        val (sql, args) = toSql()
        return SimpleSQLiteQuery(sql, args.toTypedArray())
    }
}
