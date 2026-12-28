package app.livetv.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.reflect.KProperty

/** What the person chose in Settings. Kept on the phone; the screens follow a change at once. */
object Options {
    /** 0 English, 1 Hindi, 2 Maithili. Version 3.1 had only the first two, as "hindi". */
    var language by Option("language", if (Store.option("hindi", false)) 1 else 0)
    /** 0, 1 or 2: how much larger than the phone's own setting. */
    var textSize by Option("textSize", 0)
    /** Whether the slide on the home screen plays, without sound. */
    var autoPlay by Option("autoPlay", false)
    var dataSaver by Option("dataSaver", false)
    /** Whether channels fill the whole screen, with the edges of the picture cut off. */
    var fill by Option("fill", false)
    /** Hours without a touch after which the television stops by itself; 0 = never. */
    var sleepAfter by Option("sleepAfter", 0)
}

class Option<T : Any>(private val name: String, first: T) {
    private var value by mutableStateOf(Store.option(name, first))
    operator fun getValue(owner: Any, property: KProperty<*>): T = value
    operator fun setValue(owner: Any, property: KProperty<*>, new: T) { value = new; Store.setOption(name, new) }
}

/** The app's own words in the chosen language. Channel names stay as they are. */
fun say(english: String, hindi: String, maithili: String) = when (Options.language) { 1 -> hindi; 2 -> maithili; else -> english }
