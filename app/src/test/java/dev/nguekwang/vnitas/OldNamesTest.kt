package dev.nguekwang.vnitas

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * The app is VNITAS-mobile. No text in the code or resources may still name it fons, Promus or unitas (the name is VNITAS, with V).
 * Allowed: the fons tab's label, and names kept for data already on phones or the repository.
 */
class OldNamesTest {
    private val allowed = setOf("fons", "fons_github_token", "promus_b2_key", "nguekwang/fons", "dev.nguekwang.unitas.")
    private val literal = Regex("\"([^\"\\\\]|\\\\.)*\"")
    private val oldName = Regex("\\b(fons|promus|unitas)\\b", RegexOption.IGNORE_CASE)

    @Test fun noOldAppNameInTexts() {
        val found = File("src/main").walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || (it.extension == "xml" && it.parentFile.name.startsWith("values"))) }
            .flatMap { f ->
                f.readLines().withIndex().flatMap { (i, line) ->
                    literal.findAll(line).map { it.value.trim('"') }
                        .filter { oldName.containsMatchIn(it) && it !in allowed }
                        .map { "${f.name}:${i + 1}: $it" }
                        .toList()
                }
            }
            .toList()
        assertEquals(emptyList<String>(), found)
    }
}
