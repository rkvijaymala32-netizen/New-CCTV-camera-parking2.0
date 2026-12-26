package com.example.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.NetworkInterface

data class NetworkStatus(
    val localIpv4: String,
    val transportLabel: String, // HOTSPOT/WIFI, CELLULAR, OFFLINE
    val hasInternet: Boolean,
    val lanReachable: Boolean
)

object NetworkHelper {

    fun inspect(context: Context): NetworkStatus {
        val localIp = findLocalIpv4()
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val hasWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val hasCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

        val isHotspotIp = localIp.startsWith("192.168.43.") || localIp.startsWith("192.168.137.")
        val transportLabel = when {
            isHotspotIp -> "LOCAL HOTSPOT"
            hasWifi -> "WI-FI LAN"
            hasCellular -> "CELLULAR"
            localIp != "127.0.0.1" -> "LOCAL LAN"
            else -> "OFFLINE READY"
        }

        return NetworkStatus(
            localIpv4 = localIp,
            transportLabel = transportLabel,
            hasInternet = hasInternet,
            lanReachable = localIp != "127.0.0.1"
        )
    }

    fun findLocalIpv4(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "127.0.0.1"
            val candidates = mutableListOf<String>()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                for (addr in addrs) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) {
                            // Prefer hotspot subnet when active
                            if (host.startsWith("192.168.43.")) return host
                            candidates.add(host)
                        }
                    }
                }
            }
            candidates.firstOrNull() ?: "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }
}
