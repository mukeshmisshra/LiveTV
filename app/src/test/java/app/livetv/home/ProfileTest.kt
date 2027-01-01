package app.livetv.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileTest {
    private fun five() = (1..Profile.MOST).fold(emptyList<Profile>()) { all, i -> all + Profile.new(all, "Name $i", "😀") }

    @Test fun theFirstOneKeepsWhatWasThereAndNobodySharesAnything() {
        val all = five()
        assertEquals("", all.first().place)
        for (of in listOf<(Profile) -> Any>({ it.id }, { it.color }, { it.place })) assertEquals(Profile.MOST, all.map(of).toSet().size)
    }

    @Test fun aNewOneNeverGetsThePlaceOfTheFirstOneThatWasRemoved() {
        val left = five().drop(1)
        val new = Profile.new(left, "New", "😀")
        assertTrue(new.place.isNotEmpty() && left.none { it.place == new.place || it.color == new.color })
    }

    @Test fun isReadAsItWasKept() {
        for (name in listOf("माँ", "A  \n B\t", "👵 दादी", "x".repeat(50))) Profile.new(emptyList(), name, "face-1.jpg").let { assertEquals(it, Profile.of(it.line())) }
        assertEquals("A B", Profile.tidy(" A  \n B\t"))
        assertEquals(Profile.LONGEST, Profile.tidy("x".repeat(50)).length)
    }
}
