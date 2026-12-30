package app.livetv.home

/**
 * Whether a logo would vanish on white: some channels draw theirs, or half of it, in white for a dark background.
 * Only the outline counts, where the logo meets what is behind it: white letters inside a red box are seen on any colour.
 * [pixels] are ARGB, row by row. No Android classes, so it runs in plain unit tests.
 */
fun pale(pixels: IntArray, width: Int): Boolean {
    val height = pixels.size / width
    fun clear(x: Int, y: Int) = x in 0 until width && y in 0 until height && pixels[y * width + x] ushr 24 < 60
    var outline = 0; var white = 0; var dark = 0
    for (y in 0 until height) for (x in 0 until width) {
        val p = pixels[y * width + x]
        if (p ushr 24 < 200 || !(clear(x - 2, y) || clear(x + 2, y) || clear(x, y - 2) || clear(x, y + 2))) continue
        outline++
        val light = 0.299 * (p shr 16 and 255) + 0.587 * (p shr 8 and 255) + 0.114 * (p and 255)
        if (light > 222) white++ else if (light < 70) dark++
    }
    return white > outline * 0.2 && white > dark
}
