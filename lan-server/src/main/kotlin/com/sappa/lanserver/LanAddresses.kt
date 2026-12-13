package com.sappa.lanserver

import java.net.Inet4Address
import java.net.NetworkInterface

/** Finds the addresses other devices on the same Wi-Fi (or this phone's hotspot) can reach. */
object LanAddresses {

    /**
     * Private IPv4 addresses of the interfaces that are up, Wi-Fi first. Mobile data addresses
     * (usually carrier-grade NAT, 100.64.0.0/10) and loopback are left out, since a computer on
     * the same Wi-Fi can't reach them.
     */
    fun privateIpv4(): List<String> {
        val interfaces = try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        return interfaces
            .filter { nif -> runCatching { nif.isUp && !nif.isLoopback }.getOrDefault(false) }
            .sortedBy { nif -> interfaceRank(nif.name) }
            .flatMap { nif ->
                nif.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .filter { it.isSiteLocalAddress }
                    .mapNotNull { it.hostAddress }
            }
            .distinct()
    }

    fun urls(port: Int): List<String> = privateIpv4().map { "http://$it:$port" }

    private fun interfaceRank(name: String): Int = when {
        name.startsWith("wlan") -> 0
        name.startsWith("ap") || name.startsWith("swlan") -> 1 // this phone's own hotspot
        name.startsWith("eth") || name.startsWith("en") -> 2
        else -> 3
    }
}
