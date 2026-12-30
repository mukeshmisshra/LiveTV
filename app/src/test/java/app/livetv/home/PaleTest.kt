package app.livetv.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Small drawings: a space is see-through, W white, R red, K black. */
class PaleTest {
    private fun logo(vararg rows: String): Boolean {
        val wide = rows.flatMap { row -> val r = row.flatMap { c -> List(4) { c } }; List(4) { r } } // each letter is 4 x 4 pixels
        return pale(wide.flatten().map { when (it) { 'W' -> 0xFFFFFFFF.toInt(); 'R' -> 0xFFE0202A.toInt(); 'K' -> 0xFF101010.toInt(); else -> 0 } }.toIntArray(), wide[0].size)
    }

    @Test fun `white letters need a dark background`() = assertTrue(logo("     ", " WWW ", "     "))
    @Test fun `half a white logo needs it too`() = assertTrue(logo("       ", " WW RR ", "       "))
    @Test fun `white letters inside a box do not`() = assertFalse(logo("       ", " RRRRR ", " RWWWR ", " RRRRR ", "       "))
    @Test fun `dark letters stay on white`() = assertFalse(logo("       ", " KKK W ", "       "))
    @Test fun `a picture without see-through parts stays on white`() = assertFalse(logo("WWW", "WRW", "WWW"))
}
