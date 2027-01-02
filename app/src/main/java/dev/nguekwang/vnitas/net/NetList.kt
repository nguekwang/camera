package dev.nguekwang.vnitas.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The three lists of a YouTube channel; [tab] is the last part of their address. */
enum class NetKind(val tab: String) { VIDEO("videos"), SHORT("shorts"), LIVE("streams") }

enum class NetSort { DATE, VIEWS, LENGTH }

/** One entry of a list on the net. What the site does not say in its list is null. */
data class NetItem(
    val id: String,
    val url: String,
    val title: String,
    val channel: String,
    val seconds: Long? = null,
    /** Milliseconds. On YouTube an estimate: its list only says "3 weeks ago". */
    val at: Long? = null,
    val views: Long? = null,
    val thumb: String? = null,
    val kind: NetKind = NetKind.VIDEO,
    /** Its place on the page [url], counted from 1, when that page has others too; 0 otherwise. */
    val part: Int = 0,
)

/**
 * Where a list comes from: a YouTube channel, or any other page yt-dlp can read. [key] is what was
 * typed, tidied; it never changes. [channelId] is YouTube's own ID of the channel (UC...), also of
 * the one a video or playlist belongs to. It stays when the channel changes its handle, so a
 * channel is always read by it. [title] is the channel's handle (its name when it has none, as
 * YouTube Music's own artist channels), or the title of the album, playlist or video. Both are found by [YtDlp.identify] and null until then.
 */
data class NetSource(
    val key: String, val page: String, val isChannel: Boolean,
    val channelId: String? = null, val title: String? = null,
) {
    /** What is shown. */
    val name get() = title ?: key.removePrefix("https://")

    /** Something [YtDlp.identify] could still find. */
    val unknown get() = onYoutube.containsMatchIn(page) && (title == null || isChannel && channelId == null)

    /** Everything the channel ever put up, newest first: YouTube keeps it as a playlist named after the ID. */
    val uploads get() = if (isChannel) "https://www.youtube.com/playlist?list=UU${channelId?.removePrefix("UC")}" else page

    /** The small line under [name]. */
    val about get() = channelId ?: if (title == null) "" else page.substringAfter("://").substringBefore('/')

    fun tab(kind: NetKind) = "https://www.youtube.com/channel/$channelId/${kind.tab}"

    /** Equal for two that are the same channel or page, however they were typed. */
    val same get() = channelId?.takeIf { isChannel } ?: page

    fun line() = listOf(key, channelId.orEmpty(), title.orEmpty().replace(Regex("\\s+"), " ")).joinToString("\t")

    companion object {
        val onYoutube = Regex("""^https?://(?:[\w-]+\.)?(?:youtube\.com|youtu\.be)/""", RegexOption.IGNORE_CASE)
        private val youtube = Regex("""^(?:https?://)?(?:www\.|m\.|music\.)?youtube\.com/(.+)$""", RegexOption.IGNORE_CASE)
        private val handles = Regex("""^@[^/?#\s]+""")
        private val ids = Regex("""^UC[\w-]{22}$""")
        private val old = Regex("""^(?:c|user)/[^/?#\s]+""")

        fun isChannelId(text: String?) = text != null && ids.matches(text)

        /** Reads what was typed or pasted; null when it is none of these. */
        fun of(typed: String): NetSource? {
            val text = typed.trim()
            val path = youtube.find(text)?.groupValues?.get(1)
            val part = path ?: text
            handles.find(part)?.value?.let { if (path != null || it == text) return channel(it, it) }
            val id = if (path != null && path.startsWith("channel/")) path.removePrefix("channel/").takeWhile { it !in "/?#" } else text
            if (isChannelId(id)) return channel(id, "channel/$id").copy(channelId = id)
            if (path != null) old.find(path)?.value?.let { return channel("https://youtube.com/$it", it) }
            val web = Regex("""^https?://[^/\s]+\.[^/\s]+\S*$""", RegexOption.IGNORE_CASE)
            // An address copied without its "https://" has at least a dot and then a slash.
            if (Regex("""^[\w-]+(\.[\w-]+)+/\S*$""").matches(text)) return of("https://$text")
            if (!web.matches(text)) return null
            // An album, playlist or song of YouTube Music is on YouTube under the same ID.
            val page = path?.takeIf { it.startsWith("playlist?") || it.startsWith("watch?") }?.let { "https://www.youtube.com/$it" }
            return NetSource(text, page ?: text, false)
        }

        /** Reads what [line] wrote. */
        fun ofLine(line: String): NetSource? {
            val (key, id, title) = (line.split("\t") + listOf("", "")).take(3)
            return of(key)?.let { it.copy(channelId = id.ifEmpty { it.channelId }, title = title.ifEmpty { null }) }
        }

        private fun channel(key: String, path: String) = NetSource(key, "https://www.youtube.com/$path", true)
    }
}

/** Something a search by name found: [source] as it would be added, and whose it is ([by]). */
data class NetFound(val source: NetSource, val by: String, val thumb: String? = null)

/** The filter as typed. An empty field lets everything through. */
data class NetFilter(
    val kinds: Set<NetKind> = NetKind.entries.toSet(),
    val include: String = "",
    val exclude: String = "",
    /** [include] and [exclude] are regular expressions; otherwise plain text. Case never matters. */
    val regex: Boolean = true,
    val minutesFrom: String = "",
    val minutesTo: String = "",
    /** YYYY-MM-DD, or only its start: "2026" and "2026-12" mean the whole year and month. */
    val dayFrom: String = "",
    val dayTo: String = "",
    val viewsFrom: String = "",
    val viewsTo: String = "",
) {
    fun validInclude() = valid(include)
    fun validExclude() = valid(exclude)

    private fun valid(text: String) = text.isEmpty() || pattern(text) != null

    private fun pattern(text: String): Regex? =
        if (text.isEmpty()) null
        else runCatching { Regex(if (regex) text else Regex.escape(text), RegexOption.IGNORE_CASE) }.getOrNull()

    /**
     * The entries that pass, sorted. An entry whose length, date or views are not known does not
     * pass a filter on that value. A pattern that cannot be read lets nothing through, so that
     * select all never takes more than was asked for.
     */
    fun apply(items: List<NetItem>, sort: NetSort, zone: ZoneId = ZoneId.systemDefault()): List<NetItem> {
        if (!validInclude() || !validExclude()) return emptyList()
        val with = pattern(include)
        val without = pattern(exclude)
        val seconds = range(minutesFrom, minutesTo, 60.0)
        val views = range(viewsFrom, viewsTo, 1.0)
        val passed = items.filter { i ->
            i.kind in kinds && (with == null || with.containsMatchIn(i.title)) &&
                (without == null || !without.containsMatchIn(i.title)) &&
                inside(i.seconds, seconds) && inside(i.views, views) && insideDays(i.at, zone)
        }
        return when (sort) {
            // The site's own order is newest first; estimated dates would only blur it.
            NetSort.DATE -> passed
            NetSort.VIEWS -> passed.sortedByDescending { it.views ?: -1 }
            NetSort.LENGTH -> passed.sortedByDescending { it.seconds ?: -1 }
        }
    }

    private fun range(from: String, to: String, unit: Double): Pair<Double?, Double?> =
        from.trim().toDoubleOrNull()?.times(unit) to to.trim().toDoubleOrNull()?.times(unit)

    private fun inside(value: Long?, range: Pair<Double?, Double?>): Boolean {
        val (from, to) = range
        if (from == null && to == null) return true
        if (value == null) return false
        return (from == null || value >= from) && (to == null || value <= to)
    }

    private fun insideDays(at: Long?, zone: ZoneId): Boolean {
        val from = dayFrom.trim()
        val to = dayTo.trim()
        if (from.isEmpty() && to.isEmpty()) return true
        if (at == null) return false
        val day = LocalDate.ofInstant(Instant.ofEpochMilli(at), zone).toString()
        return day >= from && (to.isEmpty() || day.take(to.length) <= to)
    }
}

/** Reads yt-dlp's list: one JSON object per line ([TEMPLATE]). */
object NetJson {
    const val TEMPLATE = "%(.{id,title,webpage_url,url,duration,timestamp,view_count,live_status,channel," +
        "playlist_channel,playlist_uploader,playlist_title,uploader,channel_id,uploader_id,playlist_index,thumbnails})j"

    fun items(out: String, source: String): List<NetItem> =
        out.lineSequence().filter { it.startsWith("{") }.mapNotNull { item(it, source) }.distinctBy { it.id }.toList().let { all ->
            val pages = all.groupingBy { it.url }.eachCount()
            all.map { if (pages.getValue(it.url) > 1) it else it.copy(part = 0) }
        }

    /** The channel's ID, and the [NetSource.title], out of yt-dlp's own JSON of a channel, playlist or video. */
    fun about(out: String, isChannel: Boolean): Pair<String?, String?> {
        val o = out.lineSequence().lastOrNull { it.startsWith("{") }
            ?.let { runCatching { Json.parseToJsonElement(it) as JsonObject }.getOrNull() } ?: return null to null
        fun text(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull
        return text("channel_id")?.takeIf(NetSource::isChannelId) to if (isChannel) text("uploader_id")?.takeIf { it.startsWith("@") } ?: text("channel") else text("title")
    }

    /**
     * What a search found. What is going on or not begun is left out, as in a list, and so are
     * channels with no handle: those YouTube makes for artists ("{name} - Topic"), which list nothing.
     */
    fun found(out: String): List<NetFound> = out.lineSequence().filter { it.startsWith("{") }.mapNotNull { line ->
        val i = item(line, "") ?: return@mapNotNull null
        val source = NetSource.of(i.url) ?: return@mapNotNull null
        val (id, title) = about(line, source.isChannel)
        if (source.isChannel && title?.startsWith("@") != true) return@mapNotNull null
        NetFound(source.copy(channelId = id, title = title), if (source.isChannel) i.title else i.channel, i.thumb)
    }.toList()

    private fun item(line: String, source: String): NetItem? {
        val o = runCatching { Json.parseToJsonElement(line) as JsonObject }.getOrNull() ?: return null
        fun text(vararg keys: String) = keys.firstNotNullOfOrNull { k -> (o[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } }
        fun number(key: String) = (o[key] as? JsonPrimitive)?.doubleOrNull
        // Going on or not begun: there is no whole file to save yet.
        if (text("live_status") in setOf("is_live", "is_upcoming")) return null
        val url = text("webpage_url", "url") ?: return null
        val id = text("id") ?: url
        return NetItem(
            // Only YouTube's IDs are the same thing everywhere; "video.mp4" is called that on many sites.
            id = if (NetSource.onYoutube.containsMatchIn(url)) id else "$url $id",
            url = url, title = text("title") ?: id,
            channel = text("channel", "playlist_channel", "playlist_uploader", "uploader", "playlist_title") ?: source,
            seconds = number("duration")?.toLong(),
            at = number("timestamp")?.let { (it * 1000).toLong() },
            views = number("view_count")?.toLong(),
            thumb = thumb(o["thumbnails"] as? JsonArray),
            part = number("playlist_index")?.toInt() ?: 0,
        )
    }

    /** The smallest picture that fills the row's square; the first when no size is given. */
    private fun thumb(all: JsonArray?): String? {
        val list = all.orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { t ->
            val url = (t["url"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            (if (url.startsWith("//")) "https:$url" else url) to ((t["width"] as? JsonPrimitive)?.doubleOrNull ?: 0.0)
        }
        return (list.filter { it.second >= 160 }.minByOrNull { it.second } ?: list.firstOrNull())?.first
    }
}
