package org.phioster.jarvis.brain

import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress

class Ipv4FirstDnsTest {
    private fun ip(s: String) = InetAddress.getByName(s)

    @Test
    fun `IPv4 kommt vor IPv6, Reihenfolge sonst unveraendert`() {
        val v6a = ip("2001:db8::1")
        val v4a = ip("192.0.2.1")
        val v6b = ip("2001:db8::2")
        val v4b = ip("192.0.2.2")
        val dns = Ipv4FirstDns(object : Dns {
            override fun lookup(hostname: String) = listOf(v6a, v4a, v6b, v4b)
        })
        assertEquals(listOf(v4a, v4b, v6a, v6b), dns.lookup("api.groq.com"))
    }

    @Test
    fun `nur IPv6 bleibt erreichbar`() {
        val v6 = ip("2001:db8::1")
        assertEquals(listOf(v6), Ipv4FirstDns.ipv4First(listOf(v6)))
    }
}
