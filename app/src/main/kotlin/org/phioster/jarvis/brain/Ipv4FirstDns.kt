package org.phioster.jarvis.brain

import okhttp3.Dns
import java.net.Inet4Address
import java.net.InetAddress

/**
 * Stellt IPv4-Adressen nach vorn. Im Heim-WLAN hat das Handy eine globale
 * IPv6-Adresse, aber keine Route; OkHttp 4 wartet dann ~3 s pro Verbindung.
 */
class Ipv4FirstDns(private val delegate: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        ipv4First(delegate.lookup(hostname))

    companion object {
        fun ipv4First(addresses: List<InetAddress>): List<InetAddress> =
            addresses.sortedBy { if (it is Inet4Address) 0 else 1 }
    }
}
