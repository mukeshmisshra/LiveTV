package app.livetv.home

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LanguagesTest {
    private val sources = File("src/main/java/app/livetv/home").listFiles()!!.map { it.readText() }

    @Test fun everyWordOfTheAppIsInEveryLanguage() {
        val text = "\"((?:[^\"\\\\]|\\\\.)*)\""
        val said = sources.flatMap { Regex("\\bsay\\((?:if \\([^)]*\\) $text else )?$text").findAll(it).flatMap { m -> m.groupValues.drop(1) } }
        val categories = sources.flatMap { Regex("to Look\\($text").findAll(it).map { m -> m.groupValues[1] } }
        val words = (said + categories).filter { it.isNotEmpty() }.map { it.replace("\\n", "\n").replace("\\\"", "\"") }.toSet()
        assertTrue(categories.size > 25 && words.size > 120)
        assertTrue("a \$ inside say() is never found in the list", words.none { '$' in it })
        assertEquals("missing", emptySet<String>(), words - Languages.WORDS.keys)
        assertEquals("not used", emptySet<String>(), Languages.WORDS.keys - words)
    }

    @Test fun everyTranslationIsCompleteAndInItsOwnScript() {
        val scripts = listOf("BENGALI", "DEVANAGARI", "TELUGU", "TAMIL", "GUJARATI", "ARABIC", "KANNADA").map { Character.UnicodeScript.valueOf(it) }
        assertEquals(Languages.NAMES.size, 3 + scripts.size)
        val gap = Regex("\\{\\d\\}")
        for ((english, all) in Languages.WORDS) {
            assertEquals(english, scripts.size, all.size)
            if (english == "en") continue
            for ((i, words) in all.withIndex()) {
                assertEquals(words, gap.findAll(english).map { it.value }.toSet(), gap.findAll(words).map { it.value }.toSet())
                assertEquals(words, english.count { it == '\n' }, words.count { it == '\n' })
                val used = words.codePoints().toArray().map { Character.UnicodeScript.of(it) }.toSet() - setOf(Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED, Character.UnicodeScript.LATIN)
                assertEquals(words, setOf(scripts[i]), used)
            }
        }
    }
}
