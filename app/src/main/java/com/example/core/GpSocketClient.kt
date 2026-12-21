package com.example.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Calendar

/**
 * Thread-safe TCP client for Generalplus GPCV4247 "GPSOCKET" control channel (Port 8081).
 * Includes fallback HTTP CGI commands for legacy Sports DV / Joyhonest firmware builds.
 */
class GpSocketClient(
    private val networkManager: WifiNetworkManager,
    private val onLog: (LogDirection, String, String, String?) -> Unit
) {
    private val ioMutex = Mutex()

    @Volatile
    private var socket: Socket? = null
    private var input: BufferedInputStream? = null
    private var output: OutputStream? = null

    @Volatile
    var connectedHost: String? = null
        private set

    val isConnected: Boolean
        get() = socket?.let { it.isConnected && !it.isClosed } == true

    suspend fun connect(host: String, port: Int, timeoutMs: Int = 2500): Boolean =
        withContext(Dispatchers.IO) {
            ioMutex.withLock {
                disconnectInternal()
                try {
                    onLog(LogDirection.INFO, "GPSOCKET", "Menghubungkan ke $host:$port...", null)
                    val s = networkManager.createBoundSocket(timeoutMs, host, port)
                    s.soTimeout = timeoutMs
                    socket = s
                    input = BufferedInputStream(s.getInputStream(), 16 * 1024)
                    output = s.getOutputStream()
                    connectedHost = host
                    onLog(LogDirection.INFO, "GPSOCKET", "Terhubung ke control socket $host:$port", null)
                    true
                } catch (e: Exception) {
                    onLog(LogDirection.WARN, "GPSOCKET", "Gagal terhubung ke $host:$port (${e.message})", null)
                    false
                }
            }
        }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            disconnectInternal()
        }
    }

    private fun disconnectInternal() {
        try {
            input?.close()
        } catch (_: Exception) { }
        try {
            output?.close()
        } catch (_: Exception) { }
        try {
            socket?.close()
        } catch (_: Exception) { }
        input = null
        output = null
        socket = null
        connectedHost = null
    }

    /**
     * Sends a GPSOCKET binary command and waits for one response packet.
     */
    suspend fun sendCommand(
        packetBytes: ByteArray,
        label: String,
        timeoutMs: Int = 2500
    ): Result<GpSocketCodec.Packet> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val s = socket
            val out = output
            val inp = input
            if (s == null || out == null || inp == null || s.isClosed) {
                return@withLock Result.failure(IllegalStateException("Control socket belum terhubung"))
            }
            try {
                s.soTimeout = timeoutMs
                onLog(LogDirection.TX, "GPSOCKET", label, packetBytes.toHex(32))
                out.write(packetBytes)
                out.flush()

                val response = GpSocketCodec.readPacket(inp)
                    ?: return@withLock Result.failure(IllegalStateException("Respons kosong dari kamera"))
                onLog(
                    if (response.isNak) LogDirection.WARN else LogDirection.RX,
                    "GPSOCKET",
                    "$label -> ${if (response.isAck) "ACK" else if (response.isNak) "NAK" else "PKT"} (${response.payload.size}B)",
                    response.toHexString(32)
                )
                Result.success(response)
            } catch (e: Exception) {
                onLog(LogDirection.ERROR, "GPSOCKET", "$label gagal: ${e.message}", null)
                Result.failure(e)
            }
        }
    }

    /**
     * Requests preview/streaming startup (required by Generalplus firmware before RTSP PLAY).
     */
    suspend fun prepareLivePreview(): Long {
        val start = System.currentTimeMillis()
        sendCommand(GpSocketCodec.buildSetMode(GpSocketCodec.MODE_RECORD), "SetMode(PREVIEW)")
        sendCommand(GpSocketCodec.buildRestartStreaming(), "RestartStreaming()")
        return (System.currentTimeMillis() - start).coerceAtLeast(1L)
    }

    suspend fun queryStatus(current: CameraStatus): Pair<CameraStatus, Long?> {
        val start = System.currentTimeMillis()
        val res = sendCommand(GpSocketCodec.buildGetStatus(), "GetDeviceStatus()")
        val rtt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        return res.fold(
            onSuccess = { pkt -> GpSocketCodec.parseDeviceStatus(pkt.payload, current) to rtt },
            onFailure = { current to null }
        )
    }

    suspend fun fetchMenuXml(): List<MenuOption> {
        val res = sendCommand(GpSocketCodec.buildGetParameterFile(), "GetParameterFile(XML)", timeoutMs = 4000)
        return res.getOrNull()?.let { pkt ->
            val xml = String(pkt.payload, StandardCharsets.UTF_8)
            GpSocketCodec.parseMenuXml(xml)
        } ?: emptyList()
    }

    suspend fun toggleRecord(host: String, streamPort: Int, useCgiFallback: Boolean): Boolean {
        if (isConnected) {
            val res = sendCommand(GpSocketCodec.buildToggleRecord(), "RecordStartStop()")
            if (res.isSuccess && res.getOrNull()?.isNak != true) return true
        }
        return if (useCgiFallback) sendCgiCommand(host, streamPort, "action=rec&value=toggle") else false
    }

    suspend fun capturePhoto(host: String, streamPort: Int, useCgiFallback: Boolean): Boolean {
        if (isConnected) {
            val res = sendCommand(GpSocketCodec.buildCapturePhoto(), "CapturePicture()")
            if (res.isSuccess && res.getOrNull()?.isNak != true) return true
        }
        return if (useCgiFallback) sendCgiCommand(host, streamPort, "action=capture") else false
    }

    suspend fun setAudioEnabled(enabled: Boolean): Boolean {
        if (!isConnected) return false
        return sendCommand(GpSocketCodec.buildToggleAudio(enabled), "AudioToggle($enabled)").isSuccess
    }

    suspend fun syncTime(calendar: Calendar = Calendar.getInstance()): Boolean {
        if (!isConnected) return false
        return sendCommand(GpSocketCodec.buildSyncTime(calendar), "SyncTime()").isSuccess
    }

    suspend fun setMenuParameter(menuId: Int, valueIndex: Int, label: String): Boolean {
        if (!isConnected) return false
        return sendCommand(GpSocketCodec.buildSetMenuParam(menuId, valueIndex), "SetMenu($label=$valueIndex)").isSuccess
    }

    suspend fun formatSdCard(): Boolean {
        if (!isConnected) return false
        return sendCommand(GpSocketCodec.buildFormatSdCard(), "FormatSDCard()", timeoutMs = 8000).isSuccess
    }

    suspend fun powerOff(): Boolean {
        if (!isConnected) return false
        return sendCommand(GpSocketCodec.buildPowerOff(), "PowerOff()").isSuccess
    }

    suspend fun fetchFileList(host: String, streamPort: Int): List<CameraMediaItem> {
        if (isConnected) {
            sendCommand(GpSocketCodec.buildSetMode(GpSocketCodec.MODE_PLAYBACK), "SetMode(PLAYBACK)")
            sendCommand(GpSocketCodec.buildGetFileCount(), "GetFileCount()")
            val res = sendCommand(GpSocketCodec.buildGetFileList(0, 60), "GetFileList()", timeoutMs = 4500)
            sendCommand(GpSocketCodec.buildSetMode(GpSocketCodec.MODE_RECORD), "SetMode(RECORD)")
            val parsed = res.getOrNull()?.let { GpSocketCodec.parseFileList(it.payload, host, streamPort) }
            if (!parsed.isNullOrEmpty()) return parsed
        }
        // Fallback: check HTTP directory listing on port 80 / streamPort
        return fetchHttpDirectoryList(host, streamPort)
    }

    suspend fun deleteFile(index: Int): Boolean {
        if (!isConnected) return false
        return sendCommand(GpSocketCodec.buildDeleteFile(index), "DeleteFile($index)").isSuccess
    }

    private suspend fun sendCgiCommand(host: String, port: Int, query: String): Boolean =
        withContext(Dispatchers.IO) {
            val url = "http://$host:$port/cgi-bin/command?$query"
            try {
                onLog(LogDirection.TX, "HTTP-CGI", "GET $url", null)
                val conn = networkManager.openBoundHttpConnection(url, timeoutMs = 2500)
                conn.requestMethod = "GET"
                val code = conn.responseCode
                conn.disconnect()
                onLog(LogDirection.RX, "HTTP-CGI", "HTTP $code", null)
                code in 200..299
            } catch (e: Exception) {
                onLog(LogDirection.WARN, "HTTP-CGI", "Gagal: ${e.message}", null)
                false
            }
        }

    private suspend fun fetchHttpDirectoryList(host: String, port: Int): List<CameraMediaItem> =
        withContext(Dispatchers.IO) {
            val candidates = listOf(
                "http://$host:$port/DCIM/",
                "http://$host/DCIM/",
                "http://$host:$port/?action=list"
            )
            for (url in candidates) {
                try {
                    val conn = networkManager.openBoundHttpConnection(url, timeoutMs = 2500)
                    if (conn.responseCode in 200..299) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        conn.disconnect()
                        val items = GpSocketCodec.parseFileList(
                            body.toByteArray(StandardCharsets.UTF_8),
                            host,
                            port
                        )
                        if (items.isNotEmpty()) {
                            onLog(LogDirection.RX, "HTTP-LIST", "Ditemukan ${items.size} berkas dari $url", null)
                            return@withContext items
                        }
                    } else {
                        conn.disconnect()
                    }
                } catch (_: Exception) { }
            }
            emptyList()
        }

    /**
     * Probes TCP ports on a single host to identify SQ11 / GPCV4247 cameras and measure RTT.
     */
    suspend fun probeHost(ip: String, ports: List<Pair<Int, String>>, timeoutMs: Int = 550): HostScanResult =
        withContext(Dispatchers.IO) {
            val results = ports.map { (port, service) ->
                val start = System.currentTimeMillis()
                val open = try {
                    networkManager.createBoundSocket(timeoutMs, ip, port).use { true }
                } catch (_: Exception) {
                    false
                }
                val rtt = if (open) (System.currentTimeMillis() - start).coerceAtLeast(1L) else null
                PortProbeResult(port = port, serviceName = service, isOpen = open, rttMs = rtt)
            }
            val likely = results.any { it.isOpen && it.port in setOf(8081, 8080, 8090, 554) }
            HostScanResult(ip = ip, openPorts = results, isLikelyCamera = likely)
        }
}
