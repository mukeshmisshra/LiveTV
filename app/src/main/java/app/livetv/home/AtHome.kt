package app.livetv.home

import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL

/** Someone's own devices, such as the router or a camera. A list of channels from the internet must not make the app call them. No Android classes, so it runs in plain unit tests. */
object AtHome {
    private val NUMBER = Regex("""(0x[0-9a-f]*|\d+)(\.(0x[0-9a-f]*|\d+))*""")
    private val USUAL = Regex("""(0|[1-9]\d{0,2})(\.(0|[1-9]\d{0,2})){3}""")

    fun device(a: InetAddress) = a.isSiteLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress || a.isAnyLocalAddress ||
        a is Inet6Address && a.address[0].toInt() and 0xFE == 0xFC // the newer kind of home address

    /** Read the way the connection reads it, whatever the link begins with. */
    private fun host(link: String) = runCatching { URL("http" + link.substring(link.indexOf("://"))).host.lowercase().trimEnd('.') }.getOrDefault("")

    /** Whether such an address is written in [link], also in disguise: 192.168.1.1 is 3232235777 too. Asks no one on the internet. */
    fun written(link: String): Boolean {
        val host = host(link)
        return when {
            host == "localhost" -> true
            host.startsWith("[") || USUAL.matches(host) -> runCatching { device(InetAddress.getByName(host)) }.getOrDefault(true)
            else -> NUMBER.matches(host)
        }
    }

    /** Before something is fetched: also stops a name that leads to such a device. Needs the internet, so not for the main thread. */
    fun refuse(link: String) {
        if (written(link) || runCatching { InetAddress.getAllByName(host(link)).any(::device) }.getOrDefault(false)) throw IOException("a device at home")
    }
}
