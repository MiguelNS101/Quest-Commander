package com.example.core.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.Collections

data class DiscoveredAdbDevice(
    val ipAddress: String,
    val port: Int,
    val label: String
)

/**
 * Utility for discovering Meta Quest 3 devices on the local Wi-Fi network,
 * detecting subnet typos (e.g., 192.169.x.x vs 192.168.x.x), and scanning
 * both standard ADB port 5555 and mDNS wireless debugging endpoints.
 */
class AdbNetworkScanner(private val context: Context) {

    /**
     * Returns the phone's current local Wi-Fi IPv4 address (e.g., "192.168.1.6"), or null if unavailable.
     */
    fun getLocalWifiIpv4(): String? {
        return try {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                val name = intf.name.lowercase()
                if (name.contains("wlan") || name.contains("wifi") || name.contains("eth") || name.contains("ap")) {
                    val addrs = Collections.list(intf.inetAddresses)
                    for (addr in addrs) {
                        if (!addr.isLoopbackAddress && addr is Inet4Address) {
                            return addr.hostAddress
                        }
                    }
                }
            }
            // Fallback to any non-loopback IPv4
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                for (addr in Collections.list(intf.inetAddresses)) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress
                    }
                }
            }
            null
        } catch (e: Exception) {
            Log.w("AdbNetworkScanner", "Unable to read local IPv4", e)
            null
        }
    }

    /**
     * Checks if the target IP has a subnet mismatch compared to the phone's Wi-Fi IP
     * (e.g., phone is 192.168.1.6 and user typed 192.169.1.13) and returns a suggested corrected IP.
     */
    fun getSuggestedSubnetFix(enteredIp: String): String? {
        val localIp = getLocalWifiIpv4() ?: return null
        val localParts = localIp.split(".")
        val enteredParts = enteredIp.trim().split(".")
        if (localParts.size == 4 && enteredParts.size == 4) {
            val localPrefix = "${localParts[0]}.${localParts[1]}.${localParts[2]}"
            val enteredPrefix = "${enteredParts[0]}.${enteredParts[1]}.${enteredParts[2]}"
            val hostOctet = enteredParts[3]
            if (localPrefix != enteredPrefix && hostOctet.isNotBlank() && hostOctet.all { it.isDigit() }) {
                return "$localPrefix.$hostOctet"
            }
        }
        return null
    }

    /**
     * Checks if the entered IP is actually the smartphone's own Wi-Fi IP (e.g., 192.168.1.6).
     */
    fun isSameAsLocalPhoneIp(enteredIp: String): Boolean {
        val localIp = getLocalWifiIpv4() ?: return false
        return enteredIp.trim() == localIp
    }

    /**
     * Scans the local /24 subnet for devices with port 5555 open, and queries Android NSD (mDNS)
     * for `_adb._tcp.` and `_adb-tls-connect._tcp.` services.
     */
    suspend fun scanNetworkForAdbDevices(
        onProgress: (String) -> Unit
    ): List<DiscoveredAdbDevice> = withContext(Dispatchers.IO) {
        val discovered = Collections.synchronizedList(mutableListOf<DiscoveredAdbDevice>())

        // 1. Start mDNS discovery in background
        val nsdDevices = discoverMdnsServices()

        val localIp = getLocalWifiIpv4()
        if (localIp != null) {
            val prefix = localIp.substringBeforeLast(".")
            onProgress("Escaneando sub-rede $prefix.1 - $prefix.254 ( Porta 5555 )...")

            val semaphore = Semaphore(48)
            coroutineScope {
                val jobs = (1..254).map { host ->
                    val candidateIp = "$prefix.$host"
                    async {
                        if (candidateIp != localIp) {
                            semaphore.withPermit {
                                if (isTcpPortOpen(candidateIp, 5555, 180)) {
                                    discovered.add(
                                        DiscoveredAdbDevice(
                                            ipAddress = candidateIp,
                                            port = 5555,
                                            label = "ADB Porta 5555 Aberta"
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                jobs.awaitAll()
            }
        }

        // Merge mDNS results (excluding the phone's own local IP!)
        for (nsd in nsdDevices) {
            if (nsd.ipAddress != localIp && discovered.none { it.ipAddress == nsd.ipAddress && it.port == nsd.port }) {
                discovered.add(nsd)
            }
        }

        discovered.toList()
    }

    /**
     * Scans a specific IP address for open dynamic ADB Wireless Debugging ports (30000..49999)
     * as well as 5555 when the user knows the Quest 3 IP but not the dynamic port.
     */
    suspend fun scanPortsOnHost(
        hostIp: String,
        onProgress: (Float, String) -> Unit
    ): List<Int> = withContext(Dispatchers.IO) {
        val openPorts = Collections.synchronizedList(mutableListOf<Int>())
        val trimmedHost = hostIp.trim()

        onProgress(0.02f, "Testando porta padrão 5555 em $trimmedHost...")
        if (isTcpPortOpen(trimmedHost, 5555, 250)) {
            openPorts.add(5555)
            onProgress(1.0f, "Porta 5555 encontrada!")
            return@withContext openPorts.toList()
        }

        // Also check mDNS cache first
        val mdns = discoverMdnsServices(timeoutMs = 1200)
        for (dev in mdns) {
            if (dev.ipAddress == trimmedHost && !openPorts.contains(dev.port)) {
                openPorts.add(dev.port)
            }
        }
        if (openPorts.isNotEmpty()) {
            onProgress(1.0f, "Porta encontrada via mDNS: ${openPorts.first()}")
            return@withContext openPorts.toList()
        }

        // Scan full Android ephemeral port range 30000..60999 in fast batches
        val startPort = 30000
        val endPort = 60999
        val totalPorts = endPort - startPort + 1
        val batchSize = 1500
        val semaphore = Semaphore(220)

        var scanned = 0
        for (batchStart in startPort..endPort step batchSize) {
            if (openPorts.isNotEmpty()) break
            val batchEnd = (batchStart + batchSize - 1).coerceAtMost(endPort)
            val progress = (scanned.toFloat() / totalPorts).coerceIn(0.05f, 0.98f)
            onProgress(progress, "Buscando porta dinâmica em $trimmedHost ($batchStart-$batchEnd)...")

            coroutineScope {
                (batchStart..batchEnd).map { port ->
                    async {
                        semaphore.withPermit {
                            if (openPorts.isEmpty() && isTcpPortOpen(trimmedHost, port, 120)) {
                                openPorts.add(port)
                            }
                        }
                    }
                }.awaitAll()
            }
            scanned += (batchEnd - batchStart + 1)
        }

        onProgress(1.0f, if (openPorts.isNotEmpty()) "Porta encontrada: ${openPorts.first()}" else "Varredura concluída")
        openPorts.toList()
    }

    private suspend fun discoverMdnsServices(timeoutMs: Long = 1800L): List<DiscoveredAdbDevice> {
        val results = Collections.synchronizedList(mutableListOf<DiscoveredAdbDevice>())
        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return emptyList()

        val serviceTypes = listOf("_adb._tcp.", "_adb-tls-connect._tcp.")
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()

        for (type in serviceTypes) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    try {
                        @Suppress("DEPRECATION")
                        nsdManager.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                            override fun onServiceResolved(resolvedInfo: NsdServiceInfo) {
                                val hostAddr = resolvedInfo.host?.hostAddress
                                val port = resolvedInfo.port
                                val myPhoneIp = getLocalWifiIpv4()
                                if (!hostAddr.isNullOrBlank() && port > 0 && hostAddr != myPhoneIp && hostAddr != "127.0.0.1") {
                                    results.add(
                                        DiscoveredAdbDevice(
                                            ipAddress = hostAddr,
                                            port = port,
                                            label = "Quest / Android ADB (${resolvedInfo.serviceName})"
                                        )
                                    )
                                }
                            }
                        })
                    } catch (_: Exception) {}
                }
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }
            try {
                nsdManager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
                listeners.add(listener)
            } catch (_: Exception) {}
        }

        delay(timeoutMs)

        for (listener in listeners) {
            try {
                nsdManager.stopServiceDiscovery(listener)
            } catch (_: Exception) {}
        }

        return results.toList()
    }

    private fun isTcpPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}
