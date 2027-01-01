package app.livetv.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlin.reflect.KProperty

/** The order the person gave things. No Android classes, so it runs in plain unit tests. */
object Arrange {
    /**
     * The rows of the home screen as they are until someone changes them. A television has no room for what was watched before.
     * What people make themselves is below the categories, and every new row belongs at the end: only Move up brings one higher.
     */
    fun homeRows(tv: Boolean) = listOfNotNull("slides", "again".takeIf { !tv }, "popular", "categories", "mine", "added")

    /** [all] with the ones named in [order] first, as they are there, and the others behind them as they were. */
    fun <T> first(all: List<T>, order: List<String>, key: (T) -> String): List<T> {
        val place = order.withIndex().associate { it.value to it.index }
        return all.sortedBy { place[key(it)] ?: Int.MAX_VALUE }
    }

    /** One place further up; the first one stays. */
    fun up(order: List<String>, key: String): List<String> {
        val i = order.indexOf(key)
        return if (i < 1) order else order.toMutableList().apply { add(i - 1, removeAt(i)) }
    }

    /** Without the [hidden] ones; with [only], just the ones in [order] and those of added lists, unless nothing is in [order]. */
    fun shown(all: List<Channel>, order: Collection<String>, hidden: Collection<String>, only: Boolean): List<Channel> {
        val out = hidden.toSet()
        val mine = if (only && order.isNotEmpty()) order.toSet() else null
        return all.filter { it.key !in out && (mine == null || it.place == OWN || it.key in mine) }
    }
}

/** What someone typed or pasted as the link of a web page, or null when it cannot be one. */
fun webLink(typed: String): String? = typed.trim().let { if ("://" in it) it else "https://$it" }.takeIf { Regex("(?i)https?://\\S+\\.\\S+").matches(it) }

/** A list of names that is kept on the phone; the screens follow a change at once. */
class Names(private val name: String, private val changed: () -> Unit = {}) {
    private var value by mutableStateOf(Store.list(name))
    init { Store.onTurn { value = Store.list(name) } }
    operator fun getValue(owner: Any, property: KProperty<*>) = value
    operator fun setValue(owner: Any, property: KProperty<*>, new: List<String>) { value = new; Store.save(name, new); changed() }
}

/** What the person made their own: the channels, the lists they added, and the home screen. */
object Mine {
    /** The keys of their own channels, in their order. */
    var channels by Names("mine", ::show)
    var hidden by Names("hidden", ::show)
    /** Whether only [channels] and the added [lists] are shown, which needs at least one channel. */
    val only get() = Options.onlyMine && channels.isNotEmpty()
    private fun show() {
        // Else the next one they add would hide all others at once.
        if (channels.isEmpty()) Options.onlyMine = false
        Repo.scope.launch { Repo.show() }
    }
    fun onlyMine(on: Boolean) { Options.onlyMine = on; show() }
    /** The links of the lists they added. */
    var lists by Names("ownLists")

    fun add(c: Channel) { channels = channels - c.key + c.key; if (c.key in hidden) hidden = hidden - c.key }
    fun hide(c: Channel) { hidden = hidden - c.key + c.key; if (c.key in channels) channels = channels - c.key }

    private var rowOrder by Names("rows")
    var hiddenRows by Names("hiddenRows")
    /** The rows of the home screen, from the top. */
    val rows get() = Arrange.first(Arrange.homeRows(TV), rowOrder) { it }
    fun rowUp(row: String) { rowOrder = Arrange.up(rows, row) }
}
