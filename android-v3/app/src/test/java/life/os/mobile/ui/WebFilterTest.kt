@file:Suppress("DEPRECATION")

package life.os.mobile.ui

import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import life.os.mobile.protection.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class WebFilterTest : ProtectionBase() {
    private val chrome = "com.android.chrome"
    private val rules = WebRules(WebConfig(block = setOf("bad.test"), allow = setOf("ok.adult.test"), keywords = setOf("casino")), setOf("adult.test"))
    private fun check(u: String) = rules.check(WebRules.parse(u)!!)
    private fun bar(url: String, id: String = "url_bar") = node(chrome, id, 100).also { it.text = url }

    @Test fun rulesMatchDomainsAndSearchTerms() {
        assertEquals("Known adult site", check("https://m.adult.test/x"))
        assertEquals("On your block list", check("bad.test:8080/page"))
        assertNull(check("ok.adult.test"))
        assertNull(check("notbad.test"))
        assertEquals("Blocked search term", check("google.com/search?q=best+Casino&hl=en"))
        assertEquals("Blocked search term", check("google.com/search?q=casinos"))
        assertEquals("Blocked search term", WebRules(WebConfig(keywords = setOf("casino")), emptySet()).check(WebRules.plainSearch("casino games")!!))
        assertNull(check("example.org/casino?token=casino"))
        assertNull(WebRules.parse("just some words"))
        assertNull(WebRules.parse("https://good.test@bad.test/"))
        assertEquals("example.com", WebRules.entry("https://www.Example.com/path"))
        WebFilter.rules(ctx)
        assertTrue(WebFilter.listSize > 10_000)
    }

    private fun packet(dns: ByteArray): ByteArray {
        val p = ByteArray(28 + dns.size)
        p[0] = 0x45; p[9] = 17; p[15] = 1; p[19] = 2; p[20] = 0x30; p[23] = 53; p[25] = (8 + dns.size).toByte()
        dns.copyInto(p, 28); return p
    }

    @Test fun dnsPacketsRoundTrip() {
        val p = packet(DnsPacket.probe("WWW.Bad.test"))
        val q = DnsPacket.parse(p, p.size)!!
        assertEquals("www.bad.test", q.host)
        val r = DnsPacket.wrap(q, DnsPacket.refuse(q, 3))
        assertEquals(2, r[15].toInt()); assertEquals(1, r[19].toInt())
        assertEquals(0x30, r[22].toInt())
        assertEquals(3, r[31].toInt() and 0xf)
        var sum = 0
        for (i in 0 until 20 step 2) sum += ((r[i].toInt() and 0xff) shl 8) or (r[i + 1].toInt() and 0xff)
        while (sum > 0xffff) sum = (sum and 0xffff) + (sum shr 16)
        assertEquals(0xffff, sum)
        assertNull(DnsPacket.parse(p, 30))
        assertNull(DnsPacket.question(ByteArray(20).also { it[5] = 1; it[12] = 0x7f }))
    }

    @Test fun vpnStatusIsHonest() {
        val on = WebConfig(vpn = true)
        assertEquals(ProtectionStatus.Disconnected, DnsFilter.status(on, VpnState()))
        assertEquals(ProtectionStatus.Active, DnsFilter.status(on, VpnState(VpnPhase.On)))
        val s = Robolectric.buildService(DnsFilterService::class.java).create().get()
        s.onStartCommand(Intent(), 0, 1)
        assertEquals(VpnPhase.Off, DnsFilter.state.value.phase)
        s.onRevoke()
        assertEquals(VpnPhase.Failed, DnsFilter.state.value.phase)
        DnsFilter.stop(ctx)
    }

    @Test fun onlyTheCommittedAddressBarIsRead() {
        fun read(vararg k: AccessibilityNodeInfo) = Browsers.read(node(chrome, null, 2000, false, *k), chrome)
        assertEquals("bad.test", read(bar("bad.test"))?.host)
        assertNull(read(bar("bad.test", "page_text")))
        assertNull(read(bar("bad.test").also { it.isFocused = true }))
        assertNull(read(node(chrome, null, 2000, false, bar("bad.test")).also { it.className = "android.webkit.WebView" }))
        WebFilter.update(ctx) { it.copy(browser = true, keywords = setOf("casino")) }
        connect()
        assertTrue(chrome in service.info!!.packageNames)
        show(chrome, bar("google.com/search?q=weather"))
        assertEquals(0, backs)
        show(chrome, bar("google.com/search?q=casino"))
        assertEquals(1, backs)
        assertEquals(listOf("Reason" to "Blocked search term"), service.panel!!.facts)
    }

    @Test fun screenExplainsVpnAndEditsLists() {
        start("web-filter", seeded = false)
        tap("Turn on domain filter")
        see("What passes through it")
        tap("Not now")
        assertFalse(WebFilter.load(ctx).vpn)
        tap("Block list")
        type("Domain", "example.com")
        tap("Add")
        await("saved") { "example.com" in WebFilter.load(ctx).block }
    }

    @Test fun removingASearchTermNeedsThePassword() {
        start("web-filter", seeded = false)
        LimitLock.clear(ctx)
        WebFilter.update(ctx) { it.copy(keywords = setOf("casino")) }
        tap("Search terms")
        tapIcon("Remove casino")
        see("Set a password first", substring = true)
        type("Password", "lock1")
        type("Confirm password", "lock1")
        tap("Save password")
        await("removed") { "casino" !in WebFilter.load(ctx).keywords }
        WebFilter.update(ctx) { it.copy(keywords = setOf("casino")) }
        tap("Search terms")
        tapIcon("Remove casino")
        see("Enter the password to remove this limit.", substring = true)
        type("Password", "wrong")
        tap("Unlock")
        see("That password is wrong.")
        assertTrue("casino" in WebFilter.load(ctx).keywords)
        type("Password", "lock1")
        tap("Unlock")
        await("removed again") { "casino" !in WebFilter.load(ctx).keywords }
    }
}
