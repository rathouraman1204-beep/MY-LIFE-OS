package life.os.mobile.protection

import android.content.Context
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import life.os.mobile.R
import java.io.InputStream
import java.net.IDN
import java.net.URLDecoder
import java.text.Normalizer

data class WebConfig(
    val vpn: Boolean = false,
    val browser: Boolean = false,
    val adult: Boolean = true,
    val block: Set<String> = emptySet(),
    val allow: Set<String> = emptySet(),
    val keywords: Set<String> = emptySet(),
)

/** The result of checking an address. The address itself is dropped. */
data class Address(val host: String, val searches: List<String>)

class WebRules(val config: WebConfig, private val adultList: Set<String>) {
    private val terms = config.keywords.map { fold(it) }.filter { it.isNotEmpty() }

    fun domain(host: String): String? = when {
        matches(host, config.allow) -> null
        matches(host, config.block) -> "On your block list"
        config.adult && matches(host, adultList) -> "Known adult site"
        else -> null
    }

    fun check(a: Address): String? {
        if (a.host.isNotEmpty() && matches(a.host, config.allow)) return null
        if (a.host.isNotEmpty()) domain(a.host)?.let { return it }
        return if (a.searches.any { s -> val f = fold(s); terms.any { it in f } }) "Blocked search term" else null
    }

    companion object {
        private val FORMAT = Regex("\\p{Cf}")
        private val SEP = Regex("[^\\p{L}\\p{N}\\p{M}]+")
        private val KEYS = setOf("q", "query", "search", "search_query", "search_term", "searchquery", "keyword", "keywords", "wd", "p", "text", "qs", "k")

        fun fold(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase().replace(FORMAT, "").replace(SEP, " ").trim()

        fun host(raw: String): String? {
            if (raw.isEmpty() || raw.length > 254) return null
            val h = runCatching { IDN.toASCII(raw, IDN.USE_STD3_ASCII_RULES).lowercase().removeSuffix(".") }.getOrNull() ?: return null
            return h.takeIf { it.length <= 253 && it.indexOf('.') > 0 && !it.endsWith('.') && ".." !in it }
        }

        /** Accepts a domain or a pasted link from the user. */
        fun entry(raw: String): String? = parse(raw.trim().removePrefix("*."))?.host?.removePrefix("www.")?.takeIf { h -> !h.all { it.isDigit() || it == '.' } }

        fun matches(host: String, set: Set<String>): Boolean {
            if (set.isEmpty()) return false
            var h = host
            while (h.indexOf('.') > 0) {
                if (h in set) return true
                h = h.substringAfter('.')
            }
            return false
        }

        fun load(input: InputStream): Set<String> = input.bufferedReader().useLines { l -> l.filter { it.startsWith("*.") }.map { it.substring(2).trim() }.toHashSet() }

        private fun decode(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

        fun parse(text: CharSequence?): Address? {
            if (text.isNullOrEmpty() || text.length > 8192) return null
            var raw = text.toString().replace(FORMAT, "").trim()
            raw = when {
                raw.startsWith("https://", true) -> raw.substring(8)
                raw.startsWith("http://", true) -> raw.substring(7)
                else -> raw
            }
            val end = raw.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) raw.length else it }
            val authority = raw.substring(0, end)
            if ('@' in authority || ' ' in authority) return null
            val h = host(authority.replace(Regex(":[0-9]+$"), "")) ?: return null
            val query = raw.substringBefore('#').substringAfter('?', "")
            val searches = query.split('&').mapNotNull { f ->
                val k = decode(f.substringBefore('=', "")).lowercase()
                if (k in KEYS || (k == "p" && h.endsWith(".yahoo.com"))) decode(f.substringAfter('=')) else null
            }
            return Address(h, searches)
        }

        /** A committed address bar that is a search phrase rather than a site address. */
        fun plainSearch(text: CharSequence?): Address? {
            if (text.isNullOrEmpty() || text.length > 512) return null
            val raw = text.toString().replace(FORMAT, "").trim()
            if (raw.length < 2 || parse(raw) != null) return null
            if ('.' in raw && ' ' !in raw) return null
            return Address("", listOf(raw))
        }
    }
}

object WebFilter {
    @Volatile private var adultList: Set<String> = emptySet()
    val listSize get() = adultList.size

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("amax_web", Context.MODE_PRIVATE)
    private fun set(c: Context, k: String) = prefs(c).getStringSet(k, emptySet())!!.toSet()

    fun load(c: Context): WebConfig {
        val p = prefs(c)
        return WebConfig(p.getBoolean("vpn", false), p.getBoolean("browser", false), p.getBoolean("adult", true), set(c, "block"), set(c, "allow"), set(c, "keywords"))
    }

    fun update(c: Context, change: (WebConfig) -> WebConfig) {
        val n = change(load(c))
        prefs(c).edit().putBoolean("vpn", n.vpn).putBoolean("browser", n.browser).putBoolean("adult", n.adult)
            .putStringSet("block", n.block).putStringSet("allow", n.allow).putStringSet("keywords", n.keywords).apply()
        Protection.changed()
    }

    /** Call off the main thread the first time. */
    @Synchronized fun rules(c: Context): WebRules {
        val config = load(c)
        if (config.adult && adultList.isEmpty()) adultList = runCatching { WebRules.load(c.resources.openRawResource(R.raw.oisd_nsfw_small)) }.getOrDefault(emptySet())
        return WebRules(config, adultList)
    }

    fun browserStatus(c: Context, config: WebConfig, link: ServiceLink): ProtectionStatus = when {
        !config.browser -> ProtectionStatus.Off
        !Protection.hasAccess(c) -> ProtectionStatus.NeedsAccess
        !link.connected -> ProtectionStatus.Disconnected
        link.issue != null -> ProtectionStatus.Problem
        else -> ProtectionStatus.Active
    }
}

/** Reads only the committed address in a known browser toolbar. */
object Browsers {
    private val chromium = listOf("url_bar", "location_bar_url")
    val ids = mapOf(
        "com.android.chrome" to chromium, "com.chrome.beta" to chromium, "com.brave.browser" to chromium, "com.microsoft.emmx" to chromium,
        "org.mozilla.firefox" to listOf("mozac_browser_toolbar_url_view", "ADDRESSBAR_URL_BOX"),
        "com.sec.android.app.sbrowser" to listOf("location_bar_edit_text", "url_bar"),
        "com.vivo.browser" to listOf("url_bar", "address_bar", "url_edit_text", "address_bar_text"),
        "com.android.browser" to listOf("url_bar", "address_bar", "url_edit_text", "address_bar_text"),
    )
    const val NAMES = "Chrome, Chrome Beta, Brave, Edge, Firefox, Samsung Internet, and some Vivo Browser versions"

    private fun page(n: AccessibilityNodeInfo) = n.className?.toString().orEmpty().let { it.endsWith("WebView") || it.endsWith("ContentView") || it.endsWith("GeckoView") }

    fun read(root: AccessibilityNodeInfo, pkg: String): Address? {
        val names = ids[pkg] ?: return null
        var budget = 80
        var done = false
        fun walk(n: AccessibilityNodeInfo, depth: Int): Address? {
            if (--budget < 0 || depth > 16 || done || page(n) || n.isPassword || n.packageName?.toString() != pkg) return null
            val id = n.viewIdResourceName?.substringAfter(":id/")
            if (id != null && id in names && n.isVisibleToUser && !Rect().also { n.getBoundsInScreen(it) }.isEmpty) {
                done = true
                return if (n.isFocused || n.isShowingHintText) null else WebRules.parse(n.text) ?: WebRules.plainSearch(n.text)
            }
            if (n.isEditable) return null
            for (i in 0 until n.childCount) {
                if (budget <= 0 || done) break
                val child = n.getChild(i) ?: continue
                try { walk(child, depth + 1)?.let { return it } } finally { releaseNode(child) }
            }
            return null
        }
        return walk(root, 0)
    }
}
