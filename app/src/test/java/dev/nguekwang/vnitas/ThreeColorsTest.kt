package dev.nguekwang.vnitas

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The app uses #333333, #666666 and #F3F3F3 and nothing else, nothing see-through (owner,
 * 2026-12-31). Every color written in the sources must be one of them, fully opaque, or fully
 * clear (no paint). What the user makes is the exception: the drawing color picker, a new
 * picture's background and a movie's caption are the work's colors, not the app's.
 */
class ThreeColorsTest {
    private val allowed = setOf("333333", "666666", "F3F3F3")
    /** Syntax highlighting has four more, for text in a document only (owner, 2027-01-01). */
    private val syntax = setOf("9FC5E8", "B6D7A8", "F9CB9C", "B7B7B7")
    private val userWork = setOf("ImageEditor.kt", "Movie.kt")

    @Test
    fun onlyTheThreeColors() {
        val hex = Regex("""(?:Color\(0x|0x|#)([0-9A-Fa-f]{8}|[0-9A-Fa-f]{6})\b""")
        val bad = mutableListOf<String>()
        File("src/main").walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "xml") && it.name !in userWork }
            .forEach { f ->
                f.readLines().forEachIndexed { i, line ->
                    if (line.trimStart().startsWith("//") || line.trimStart().startsWith("*")) return@forEachIndexed
                    hex.findAll(line).forEach { m ->
                        val v = m.groupValues[1].uppercase()
                        if (!line.contains("Color(0x") && !line.contains("#") && !line.contains(".toInt()")) return@forEach
                        val alpha = if (v.length == 8) v.take(2) else "FF"
                        val rgb = v.takeLast(6)
                        val clear = v == "00000000"
                        if (!clear && (alpha != "FF" || rgb !in allowed && !(f.name == "Highlight.kt" && rgb in syntax))) bad += "${f.path}:${i + 1} #$v"
                    }
                }
            }
        assertEquals(emptyList<String>(), bad)
    }

    @Test
    fun noDimmerText() {
        // "#666666 is never text" and "nothing see-through": no copy(alpha = ...) of a color.
        val bad = File("src/main/java").walkTopDown().filter { it.isFile && it.extension == "kt" && it.name !in userWork }
            .flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (l.contains(".copy(alpha")) "${f.path}:${i + 1}" else null } }
            .toList()
        assertEquals(emptyList<String>(), bad)
    }
}
