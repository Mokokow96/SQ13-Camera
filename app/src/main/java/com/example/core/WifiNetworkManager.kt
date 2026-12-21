package com.example.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

/**
 * Android 7 (API 24) through Android 16 (API 36/37) compatible Wi-Fi network manager.
 *
 * Solves the #1 failure of stock Sports DV (Joyhonest) on modern Android:
 * when connected to a camera Wi-Fi AP with NO internet access, Android silently routes
 * TCP/UDP sockets over cellular 4G/5G unless bound explicitly to the Wi-Fi Network object.
 */
class WifiNetworkManager(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val _networkInfo = MutableStateFlow(readCurrentNetworkInfo())
    val networkInfo: StateFlow<NetworkInfo> = _networkInfo.asStateFlow()

    @Volatile
    private var activeWifiNetwork: Network? = null

    @Volatile
    private var specifierCallback: ConnectivityManager.NetworkCallback? = null

    private val wifiMonitorCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            activeWifiNetwork = network
            refreshNetworkInfo()
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                activeWifiNetwork = network
            }
            refreshNetworkInfo(caps)
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            refreshNetworkInfo()
        }

        override fun onLost(network: Network) {
            if (activeWifiNetwork == network) {
                activeWifiNetwork = findExistingWifiNetwork()
            }
            refreshNetworkInfo()
        }
    }

    fun startMonitoring() {
        try {
            activeWifiNetwork = findExistingWifiNetwork()
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, wifiMonitorCallback)
            refreshNetworkInfo()
        } catch (_: Exception) {
            refreshNetworkInfo()
        }
    }

    fun stopMonitoring() {
        try {
            connectivityManager.unregisterNetworkCallback(wifiMonitorCallback)
        } catch (_: Exception) { }
        releaseSpecifier()
    }

    fun bindToCameraWifi(enabled: Boolean): Boolean {
        val target = if (enabled) activeWifiNetwork ?: findExistingWifiNetwork() else null
        return try {
            connectivityManager.bindProcessToNetwork(target)
            refreshNetworkInfo()
            target != null || !enabled
        } catch (_: Exception) {
            false
        }
    }

    fun bindDatagram(socket: java.net.DatagramSocket) {
        runCatching { (activeWifiNetwork ?: findExistingWifiNetwork())?.bindSocket(socket) }
    }

    fun createBoundSocket(connectTimeoutMs: Int = 2500, host: String, port: Int): Socket {
        val net = activeWifiNetwork ?: findExistingWifiNetwork()
        val socket = net?.socketFactory?.createSocket() ?: Socket()
        socket.tcpNoDelay = true
        socket.receiveBufferSize = 64 * 1024
        socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
        return socket
    }

    fun openBoundHttpConnection(urlString: String, timeoutMs: Int = 3500): HttpURLConnection {
        val url = URL(urlString)
        val net = activeWifiNetwork ?: findExistingWifiNetwork()
        val conn = (if (net != null) net.openConnection(url) else url.openConnection()) as HttpURLConnection
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.useCaches = false
        return conn
    }

    fun getCandidateGatewayIps(configuredIp: String): List<String> {
        val list = linkedSetOf<String>()
        if (configuredIp.isNotBlank()) list.add(configuredIp.trim())
        _networkInfo.value.gatewayIp?.takeIf { it.isNotBlank() }?.let { list.add(it) }
        list.addAll(
            listOf(
                "192.168.25.1",
                "192.168.0.1",
                "192.168.100.1",
                "192.168.169.1",
                "192.168.1.1"
            )
        )
        return list.toList()
    }

    /**
     * One-tap Wi-Fi connection helper using WifiNetworkSpecifier on Android 10+ (API 29+)
     * with automatic fallback to system Wi-Fi Settings panel on Android 7–9.
     */
    fun requestCameraWifiConnection(
        ssidPrefix: String,
        onConnected: (String) -> Unit,
        onUnavailable: () -> Unit
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                releaseSpecifier()
                val specifier = WifiNetworkSpecifier.Builder()
                    .setSsidPattern(android.os.PatternMatcher(ssidPrefix, android.os.PatternMatcher.PATTERN_PREFIX))
                    .build()
                val request = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .setNetworkSpecifier(specifier)
                    .build()
                val cb = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        activeWifiNetwork = network
                        connectivityManager.bindProcessToNetwork(network)
                        refreshNetworkInfo()
                        onConnected(ssidPrefix)
                    }

                    override fun onUnavailable() {
                        onUnavailable()
                    }
                }
                specifierCallback = cb
                connectivityManager.requestNetwork(request, cb)
            } catch (_: Exception) {
                openSystemWifiSettings()
            }
        } else {
            openSystemWifiSettings()
        }
    }

    fun releaseSpecifier() {
        specifierCallback?.let {
            try {
                connectivityManager.unregisterNetworkCallback(it)
            } catch (_: Exception) { }
            specifierCallback = null
        }
    }

    fun openSystemWifiSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            context.startActivity(
                Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun refreshNetworkInfo(providedCaps: NetworkCapabilities? = null) {
        _networkInfo.value = readCurrentNetworkInfo(providedCaps)
    }

    private fun readCurrentNetworkInfo(providedCaps: NetworkCapabilities? = null): NetworkInfo {
        val net = activeWifiNetwork ?: findExistingWifiNetwork()
        val caps = providedCaps ?: net?.let { connectivityManager.getNetworkCapabilities(it) }
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

        val linkProps = net?.let { connectivityManager.getLinkProperties(it) }
        val localIp = linkProps?.linkAddresses
            ?.firstOrNull { it.address is Inet4Address }
            ?.address?.hostAddress

        val gatewayIp = linkProps?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress
            ?: deriveGatewayFromLocalIp(localIp)

        val wifiInfo = extractWifiInfo(caps)
        val rawSsid = wifiInfo?.ssid?.trim('"')
        val cleanSsid = if (rawSsid.isNullOrBlank() || rawSsid == "<unknown ssid>") null else rawSsid

        val hasNearby = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val hasLocalNetwork = try {
            if (Build.VERSION.SDK_INT >= 36) {
                // Check runtime status of ACCESS_LOCAL_NETWORK if declared on Android 16+
                ContextCompat.checkSelfPermission(context, "android.permission.ACCESS_LOCAL_NETWORK") ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        } catch (_: Exception) {
            true
        }

        val hasLocation = if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O..Build.VERSION_CODES.S_V2) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val bound = connectivityManager.boundNetworkForProcess != null

        return NetworkInfo(
            isWifiConnected = isWifi,
            isBoundToWifi = bound,
            ssid = cleanSsid,
            localIp = localIp,
            gatewayIp = gatewayIp,
            rssiDbm = wifiInfo?.rssi?.takeIf { it in -120..-1 },
            linkSpeedMbps = wifiInfo?.linkSpeed?.takeIf { it > 0 },
            hasInternet = hasInternet,
            androidVersionLabel = formatAndroidVersion(),
            apiLevel = Build.VERSION.SDK_INT,
            hasNearbyWifiPerm = hasNearby,
            hasLocalNetworkPerm = hasLocalNetwork,
            hasLocationPerm = hasLocation
        )
    }

    @Suppress("DEPRECATION")
    private fun extractWifiInfo(caps: NetworkCapabilities?): WifiInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                (caps?.transportInfo as? WifiInfo) ?: wifiManager?.connectionInfo
            } else {
                wifiManager?.connectionInfo
            }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun findExistingWifiNetwork(): Network? {
        return try {
            connectivityManager.allNetworks.firstOrNull { network ->
                connectivityManager.getNetworkCapabilities(network)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun deriveGatewayFromLocalIp(localIp: String?): String? {
        if (localIp.isNullOrBlank()) return null
        val parts = localIp.split('.')
        if (parts.size != 4) return null
        return "${parts[0]}.${parts[1]}.${parts[2]}.1"
    }

    private fun formatAndroidVersion(): String {
        val release = Build.VERSION.RELEASE ?: "?"
        val sdk = Build.VERSION.SDK_INT
        return "Android $release (API $sdk)"
    }
}
