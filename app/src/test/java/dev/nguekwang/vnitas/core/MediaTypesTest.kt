package dev.nguekwang.vnitas.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaTypesTest {
    @Test fun kindsFromExtensions() {
        listOf("mp4", "mkv", "mov", "avi", "webm", "m4v", "ts").forEach { assertEquals(it, MediaKind.VIDEO, MediaTypes.kindOf("a/b.$it")) }
        listOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus").forEach { assertEquals(it, MediaKind.AUDIO, MediaTypes.kindOf("x.$it")) }
        listOf("jpg", "jpeg", "png", "webp", "gif", "heic", "avif").forEach { assertEquals(it, MediaKind.IMAGE, MediaTypes.kindOf("x.$it")) }
        assertEquals(MediaKind.VIDEO, MediaTypes.kindOf("CLIP.MP4"))
        assertEquals(MediaKind.OTHER, MediaTypes.kindOf("notes.txt"))
        assertEquals(MediaKind.OTHER, MediaTypes.kindOf(".hidden"))
        assertEquals(MediaKind.AUDIO, MediaTypes.kindOf("noext", "audio/mpeg"))
    }

    @Test fun pathHelpers() {
        assertEquals("a/b/", MediaTypes.parentOf("a/b/c.mp3"))
        assertEquals("", MediaTypes.parentOf("c.mp3"))
        assertEquals("a/", MediaTypes.parentOf("a/b/"))
        assertEquals("c.mp3", MediaTypes.nameOf("a/b/c.mp3"))
        assertEquals("b", MediaTypes.nameOf("a/b/"))
        assertEquals(listOf("a/", "a/b/"), MediaTypes.ancestors("a/b/c.mp3"))
        assertEquals(emptyList<String>(), MediaTypes.ancestors("c.mp3"))
    }

    @Test fun encodePathKeepsSlashesAndEncodesUtf8() {
        assertEquals("music/%E6%9B%B2%20A%2B.mp3", MediaTypes.encodePath("music/曲 A+.mp3"))
        assertEquals("a-b_c.~d/e.jpg", MediaTypes.encodePath("a-b_c.~d/e.jpg"))
        assertEquals("100%25.png", MediaTypes.encodePath("100%.png"))
    }

    @Test fun formatting() {
        assertEquals("00:01:05", Format.duration(65_000))
        assertEquals("00:00:00", Format.duration(0))
        assertEquals("00:12:34", Format.duration(754_400))
        assertEquals("01:01:01", Format.duration(3_661_000))
        assertEquals("00:00:00", Format.duration(-5))
        assertEquals("1.5 KB", Format.size(1536))
        assertEquals("512 B", Format.size(512))
    }
}
