package app.livetv.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.reflect.KProperty

/** What the person chose in Settings. Kept on the phone; the screens follow a change at once. */
object Options {
    /** The place in Languages.NAMES: 0 English, 1 Hindi, 2 Maithili and so on. Version 3.1 had only the first two, as "hindi". */
    var language by Option("language", if (Store.option("hindi", false)) 1 else 0)
    /** 0, 1 or 2: how much larger than the phone's own setting. */
    var textSize by Option("textSize", 0)
    /** Whether the picture on top of the home screen plays, with its sound. On a television it does unless it is turned off: there it follows the remote. */
    var autoPlay by Option("autoPlay", TV)
    var dataSaver by Option("dataSaver", false)
    /** Whether channels fill the whole screen, with the edges of the picture cut off. */
    var fill by Option("fill", false)
    /** The sharpest picture that is asked for, in lines; 0 = whatever suits the screen and the internet. */
    var quality by Option("quality", 0)
    /** On a phone: whether the channel goes on in a small window while another app is used. */
    var window by Option("window", true)
    /** On a phone: whether the sound goes on when the screen is turned off. */
    var sound by Option("sound", false)
    /** Whether only the person's own channels are shown anywhere. */
    var onlyMine by Option("onlyMine", false)
    /** Hours without a touch after which the television stops by itself; 0 = never. */
    var sleepAfter by Option("sleepAfter", 0)
}

class Option<T : Any>(private val name: String, first: T) {
    private var value by mutableStateOf(Store.option(name, first))
    init { Store.onTurn { value = Store.option(name, first) } }
    operator fun getValue(owner: Any, property: KProperty<*>): T = value
    operator fun setValue(owner: Any, property: KProperty<*>, new: T) { value = new; Store.setOption(name, new) }
}

/** The app's own words in the chosen language, with [parts] in place of {0}, {1}. The other languages are in Languages.kt. Channel names stay as they are. */
fun say(english: String, hindi: String, maithili: String, vararg parts: Any): String {
    val words = when (val language = Options.language) { 0 -> english; 1 -> hindi; 2 -> maithili; else -> Languages.WORDS[english]?.getOrNull(language - 3) ?: english }
    return parts.foldIndexed(words) { i, text, part -> text.replace("{$i}", "$part") }
}
