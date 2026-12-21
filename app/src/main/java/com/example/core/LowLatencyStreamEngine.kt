package com.example.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Process
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Ultra-low-latency live video engine tailored for Generalplus GPCV4247 SQ11/SQ13/SQ23 cameras.
 *
 * Supports:
 * 1) RTSP + RTP/MJPEG (RFC 2435 Payload Type 26) over UDP (lowest latency, drop-late-frames)
 * 2) RTSP interleaved RTP/MJPEG over TCP (stable across restrictive Wi-Fi links)
 * 3) Direct HTTP MJPEG multipart stream (ports 8080 / 8090 / custom)
 *
 * Performance optimizations:
 * - High-priority dedicated decode loop (THREAD_PRIORITY_DISPLAY)
 * - Reusable inBitmap pool to avoid GC stutter on Android 7-16
 * - Direct Bitmap callback (rendered on SurfaceView canvas, zero Compose recomposition per frame)
 */
class LowLatencyStreamEngine(
    private val networkManager: WifiNetworkManager,
    private val onFrame: (Bitmap) -> Unit,
    private val onTelemetry: (StreamTelemetry) -> Unit,
    private val onLog: (LogDirection, String, String, String?) -> Unit
) {
    private val scope = CoroutineScope(Dispatchers.IO)
    private var streamJob: Job? = null
    private val running = AtomicBoolean(false)

    // Reusable decode buffer pool (double-buffered so UI thread never races decoder)
    private var poolA: Bitmap? = null
    private var poolB: Bitmap? = null
    private var usePoolA = true

    @Volatile
    var latestFrameBitmap: Bitmap? = null
        private set

    // Telemetry counters
    private val frameCounter = AtomicLong(0)
    private val totalFrames = AtomicLong(0)
    private val totalDropped = AtomicLong(0)
    private val byteCounter = AtomicLong(0)
    private var lastSampleTime = 0L
    private var lastWidth = 0
    private var lastHeight = 0
    private var lastCodec = "—"
    private val latencyWindow = ArrayDeque<Long>()

    fun startStream(
        host: String,
        streamPort: Int,
        altStreamPort: Int,
        profile: ProtocolProfile,
        transport: StreamTransport,
        bufferPolicy: BufferPolicy,
        onConnected: (activeUrl: String, protocolName: String) -> Unit,
        onFailed: (String) -> Unit
    ) {
        stopStream()
        running.set(true)
        lastSampleTime = System.currentTimeMillis()
        frameCounter.set(0)
        byteCounter.set(0)
        totalFrames.set(0)
        totalDropped.set(0)
        latencyWindow.clear()

        streamJob = scope.launch {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
            } catch (_: Exception) { }

            val attempts = buildAttemptList(host, streamPort, altStreamPort, profile, transport)
            var lastError = "Tidak ada stream video yang merespons"

            for (attempt in attempts) {
                if (!running.get() || !isActive) return@launch
                try {
                    when (attempt.kind) {
                        AttemptKind.RTSP_UDP -> {
                            onLog(LogDirection.INFO, "RTSP-UDP", "Mencoba ${attempt.url}", null)
                            runRtspUdp(attempt.host, attempt.port, attempt.path, attempt.url, bufferPolicy, onConnected)
                        }
                        AttemptKind.RTSP_TCP -> {
                            onLog(LogDirection.INFO, "RTSP-TCP", "Mencoba ${attempt.url}", null)
                            runRtspTcpInterleaved(attempt.host, attempt.port, attempt.path, attempt.url, bufferPolicy, onConnected)
                        }
                        AttemptKind.HTTP_MJPEG -> {
                            onLog(LogDirection.INFO, "MJPEG", "Mencoba ${attempt.url}", null)
                            runHttpMjpeg(attempt.url, bufferPolicy, onConnected)
                        }
                    }
                    if (!running.get()) return@launch
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    lastError = e.message ?: "Koneksi stream terputus"
                    onLog(LogDirection.WARN, attempt.kind.name, "Gagal ${attempt.url}: $lastError", null)
                }
            }

            if (running.get()) {
                running.set(false)
                emitTelemetry(isStreaming = false, latencyMs = 0L)
                onFailed(lastError)
            }
        }
    }

    fun stopStream() {
        running.set(false)
        streamJob?.cancel()
        streamJob = null
        emitTelemetry(isStreaming = false, latencyMs = 0L)
    }

    private enum class AttemptKind { RTSP_UDP, RTSP_TCP, HTTP_MJPEG }
    private data class StreamAttempt(val kind: AttemptKind, val host: String, val port: Int, val path: String, val url: String)

    private fun buildAttemptList(
        host: String,
        streamPort: Int,
        altPort: Int,
        profile: ProtocolProfile,
        transport: StreamTransport
    ): List<StreamAttempt> {
        val rtspKind = if (transport == StreamTransport.UDP_LOW_LATENCY) AttemptKind.RTSP_UDP else AttemptKind.RTSP_TCP
        val rtspAltKind = if (transport == StreamTransport.UDP_LOW_LATENCY) AttemptKind.RTSP_TCP else AttemptKind.RTSP_UDP

        val rtspMain = StreamAttempt(rtspKind, host, streamPort, "/?action=stream", "rtsp://$host:$streamPort/?action=stream")
        val rtspMainAlt = StreamAttempt(rtspAltKind, host, streamPort, "/?action=stream", "rtsp://$host:$streamPort/?action=stream")
        val rtsp554 = StreamAttempt(rtspKind, host, 554, "/", "rtsp://$host:554/")
        val httpMain = StreamAttempt(AttemptKind.HTTP_MJPEG, host, streamPort, "/?action=stream", "http://$host:$streamPort/?action=stream")
        val httpAlt1 = StreamAttempt(
            AttemptKind.HTTP_MJPEG, host, altPort,
            "/?&AUDIO=YES&CHOPIMAGE=YES&STREAM=YES&WANTIMAGE=0.JPG&SENDEMPTYIMAGES=NO",
            "http://$host:$altPort/?&AUDIO=YES&STREAM=YES"
        )
        val httpAlt2 = StreamAttempt(AttemptKind.HTTP_MJPEG, host, altPort, "/stream.jpg", "http://$host:$altPort/stream.jpg")

        return when (profile) {
            ProtocolProfile.AUTO -> listOf(rtspMain, rtspMainAlt, httpMain, rtsp554, httpAlt1, httpAlt2)
            ProtocolProfile.GPSOCKET_RTSP -> listOf(rtspMain, rtspMainAlt, rtsp554)
            ProtocolProfile.HTTP_MJPEG -> listOf(httpMain, httpAlt1, httpAlt2)
            ProtocolProfile.LEGACY_CGI -> listOf(httpAlt1, httpMain, httpAlt2)
        }
    }

    private fun runRtspUdp(
        host: String,
        port: Int,
        path: String,
        url: String,
        bufferPolicy: BufferPolicy,
        onConnected: (String, String) -> Unit
    ) {
        var rtpSocket: DatagramSocket? = null
        var rtspSocket: Socket? = null
        try {
            rtpSocket = ((50000..50100 step 2).firstNotNullOfOrNull { runCatching { DatagramSocket(it) }.getOrNull() } ?: DatagramSocket(0)).apply {
                networkManager.bindDatagram(this)
                receiveBufferSize = 256 * 1024
                soTimeout = bufferPolicy.socketTimeoutMs
            }
            val clientRtpPort = rtpSocket.localPort
            val clientRtcpPort = clientRtpPort + 1

            rtspSocket = networkManager.createBoundSocket(bufferPolicy.socketTimeoutMs, host, port)
            rtspSocket.soTimeout = bufferPolicy.socketTimeoutMs
            val out = rtspSocket.getOutputStream()
            val reader = BufferedReader(InputStreamReader(rtspSocket.getInputStream(), StandardCharsets.US_ASCII))

            // 1. OPTIONS
            sendRtsp(out, "OPTIONS $url RTSP/1.0\r\nCSeq: 1\r\nUser-Agent: SQ11Pro/1.0\r\n\r\n", "OPTIONS")
            readRtspResponse(reader)

            // 2. DESCRIBE
            sendRtsp(out, "DESCRIBE $url RTSP/1.0\r\nCSeq: 2\r\nAccept: application/sdp\r\n\r\n", "DESCRIBE")
            val desc = readRtspResponse(reader)

            // 3. SETUP (UDP unicast)
            val setupResp = setupAny(desc, url, "RTP/AVP;unicast;client_port=$clientRtpPort-$clientRtcpPort", out) { readRtspResponse(reader) }
            val session = extractSession(setupResp)

            // 4. PLAY
            val sessionHdr = if (session.isNotEmpty()) "Session: $session\r\n" else ""
            sendRtsp(out, "PLAY $url RTSP/1.0\r\nCSeq: 4\r\n${sessionHdr}Range: npt=0.000-\r\n\r\n", "PLAY")
            readRtspResponse(reader)

            lastCodec = "RTP/MJPEG UDP"
            onConnected(url, "RTSP/UDP (PT 26)")
            onLog(LogDirection.RX, "RTSP-UDP", "Streaming aktif di UDP port $clientRtpPort", null)

            val depacketizer = RtpMjpegDepacketizer()
            val packetBuf = ByteArray(2048)
            val dgram = DatagramPacket(packetBuf, packetBuf.size)
            var lastPacketTime = System.currentTimeMillis()
            var lastKeepAlive = System.currentTimeMillis()

            while (running.get()) {
                rtpSocket.receive(dgram)
                val now = System.currentTimeMillis()
                val interArrival = (now - lastPacketTime).coerceIn(1L, 999L)
                lastPacketTime = now
                byteCounter.addAndGet(dgram.length.toLong())

                val jpeg = depacketizer.pushRtpPacket(dgram.data, dgram.length)
                if (jpeg != null) {
                    val decodeStart = System.currentTimeMillis()
                    decodeAndDispatch(jpeg)
                    val decodeMs = (System.currentTimeMillis() - decodeStart).coerceAtLeast(1L)
                    recordLatency(decodeMs + (interArrival / 2))
                    totalDropped.set(depacketizer.droppedFrames)
                }

                // Keep-alive OPTIONS every 20 seconds
                if (now - lastKeepAlive > 20_000L) {
                    lastKeepAlive = now
                    try {
                        sendRtsp(out, "GET_PARAMETER $url RTSP/1.0\r\nCSeq: 5\r\n$sessionHdr\r\n", "KEEPALIVE")
                    } catch (_: Exception) { }
                }
            }

            try {
                sendRtsp(out, "TEARDOWN $url RTSP/1.0\r\nCSeq: 6\r\n$sessionHdr\r\n", "TEARDOWN")
            } catch (_: Exception) { }
        } finally {
            try { rtpSocket?.close() } catch (_: Exception) { }
            try { rtspSocket?.close() } catch (_: Exception) { }
        }
    }

    private fun runRtspTcpInterleaved(
        host: String,
        port: Int,
        path: String,
        url: String,
        bufferPolicy: BufferPolicy,
        onConnected: (String, String) -> Unit
    ) {
        var rtspSocket: Socket? = null
        try {
            rtspSocket = networkManager.createBoundSocket(bufferPolicy.socketTimeoutMs, host, port)
            rtspSocket.soTimeout = bufferPolicy.socketTimeoutMs
            val out = rtspSocket.getOutputStream()
            val bin = BufferedInputStream(rtspSocket.getInputStream(), 64 * 1024)

            sendRtsp(out, "OPTIONS $url RTSP/1.0\r\nCSeq: 1\r\n\r\n", "OPTIONS")
            readRtspTextHeader(bin)

            sendRtsp(out, "DESCRIBE $url RTSP/1.0\r\nCSeq: 2\r\nAccept: application/sdp\r\n\r\n", "DESCRIBE")
            val desc = readRtspTextHeader(bin)

            val setupResp = setupAny(desc, url, "RTP/AVP/TCP;unicast;interleaved=0-1", out) { readRtspTextHeader(bin) }
            val session = extractSession(setupResp)
            val sessionHdr = if (session.isNotEmpty()) "Session: $session\r\n" else ""

            sendRtsp(out, "PLAY $url RTSP/1.0\r\nCSeq: 4\r\n${sessionHdr}Range: npt=0.000-\r\n\r\n", "PLAY")
            readRtspTextHeader(bin)

            lastCodec = "RTP/MJPEG TCP"
            onConnected(url, "RTSP/TCP Interleaved")
            val depacketizer = RtpMjpegDepacketizer()
            val header = ByteArray(4)

            while (running.get()) {
                val first = bin.read()
                if (first == -1) break
                if (first != '$'.code) continue
                header[0] = '$'.code.toByte()
                if (!readFully(bin, header, 1, 3)) break
                val channel = header[1].toInt() and 0xFF
                val pktLen = ((header[2].toInt() and 0xFF) shl 8) or (header[3].toInt() and 0xFF)
                if (pktLen <= 0 || pktLen > 65535) continue
                val payload = ByteArray(pktLen)
                if (!readFully(bin, payload, 0, pktLen)) break
                byteCounter.addAndGet(pktLen.toLong())

                if (channel == 0) {
                    val jpeg = depacketizer.pushRtpPacket(payload, pktLen)
                    if (jpeg != null) {
                        val t0 = System.currentTimeMillis()
                        decodeAndDispatch(jpeg)
                        recordLatency((System.currentTimeMillis() - t0).coerceAtLeast(1L))
                        totalDropped.set(depacketizer.droppedFrames)
                    }
                }
            }
        } finally {
            try { rtspSocket?.close() } catch (_: Exception) { }
        }
    }

    private fun runHttpMjpeg(
        url: String,
        bufferPolicy: BufferPolicy,
        onConnected: (String, String) -> Unit
    ) {
        val conn = networkManager.openBoundHttpConnection(url, timeoutMs = bufferPolicy.socketTimeoutMs)
        conn.setRequestProperty("Connection", "Keep-Alive")
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            lastCodec = "HTTP MJPEG"
            onConnected(url, "HTTP MJPEG")
            onLog(LogDirection.RX, "MJPEG", "Stream HTTP terbuka ($code)", null)

            val inp = BufferedInputStream(conn.inputStream, 32 * 1024)
            val chunk = ByteArray(8192)
            val extractor = MjpegStreamExtractor()

            while (running.get()) {
                val read = inp.read(chunk)
                if (read == -1) break
                byteCounter.addAndGet(read.toLong())
                extractor.feed(chunk, read) { jpeg ->
                    val t0 = System.currentTimeMillis()
                    decodeAndDispatch(jpeg)
                    recordLatency((System.currentTimeMillis() - t0).coerceAtLeast(1L))
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun decodeAndDispatch(jpeg: ByteArray) {
        val targetPool = if (usePoolA) poolA else poolB
        val opts = BitmapFactory.Options().apply {
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
            if (targetPool != null && !targetPool.isRecycled) {
                inBitmap = targetPool
            }
        }

        val bitmap = try {
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, opts)
        } catch (_: IllegalArgumentException) {
            // Dimension changed; retry fresh allocation
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply {
                inMutable = true
                inPreferredConfig = Bitmap.Config.ARGB_8888
            })
        } ?: return

        if (usePoolA) poolA = bitmap else poolB = bitmap
        usePoolA = !usePoolA

        lastWidth = bitmap.width
        lastHeight = bitmap.height
        latestFrameBitmap = bitmap
        frameCounter.incrementAndGet()
        totalFrames.incrementAndGet()
        onFrame(bitmap)
    }

    private fun recordLatency(sampleMs: Long) {
        val clamped = sampleMs.coerceIn(1L, 999L)
        latencyWindow.addLast(clamped)
        while (latencyWindow.size > 24) latencyWindow.removeFirst()

        val now = System.currentTimeMillis()
        val elapsed = now - lastSampleTime
        if (elapsed >= 500L) {
            val frames = frameCounter.getAndSet(0)
            val bytes = byteCounter.getAndSet(0)
            val fps = (frames * 1000f) / elapsed.toFloat()
            val kbps = ((bytes * 8L) / elapsed).toInt()
            val avgLat = if (latencyWindow.isNotEmpty()) {
                latencyWindow.average().roundToInt().toLong()
            } else clamped
            lastSampleTime = now
            emitTelemetry(isStreaming = true, fps = fps, latencyMs = avgLat, bitrateKbps = kbps)
        }
    }

    private fun emitTelemetry(
        isStreaming: Boolean,
        fps: Float = 0f,
        latencyMs: Long = 0L,
        bitrateKbps: Int = 0
    ) {
        onTelemetry(
            StreamTelemetry(
                fps = fps,
                latencyMs = latencyMs,
                bitrateKbps = bitrateKbps,
                droppedFrames = totalDropped.get(),
                receivedFrames = totalFrames.get(),
                frameWidth = lastWidth,
                frameHeight = lastHeight,
                activeCodec = if (isStreaming) lastCodec else "—",
                isStreaming = isStreaming,
                latencyHistory = latencyWindow.toList()
            )
        )
    }

    private fun sendRtsp(out: OutputStream, request: String, label: String) {
        onLog(LogDirection.TX, "RTSP", label, null)
        out.write(request.toByteArray(StandardCharsets.US_ASCII))
        out.flush()
    }

    private fun readRtspResponse(reader: BufferedReader): String {
        val sb = StringBuilder()
        var contentLen = 0
        while (true) {
            val line = reader.readLine() ?: break
            sb.append(line).append("\r\n")
            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                contentLen = line.substringAfter(':').trim().toIntOrNull() ?: 0
            }
            if (line.isEmpty()) break
        }
        if (contentLen > 0) {
            val body = CharArray(contentLen)
            var off = 0
            while (off < contentLen) {
                val r = reader.read(body, off, contentLen - off)
                if (r == -1) break
                off += r
            }
            sb.append(body, 0, off)
        }
        return sb.toString()
    }

    private fun readRtspTextHeader(bin: BufferedInputStream): String {
        val sb = StringBuilder()
        var contentLen = 0
        while (true) {
            val line = readAsciiLine(bin) ?: break
            sb.append(line).append("\r\n")
            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                contentLen = line.substringAfter(':').trim().toIntOrNull() ?: 0
            }
            if (line.isEmpty()) break
        }
        if (contentLen > 0) {
            val body = ByteArray(contentLen)
            readFully(bin, body, 0, contentLen)
            sb.append(String(body, StandardCharsets.US_ASCII))
        }
        return sb.toString()
    }

    private fun readAsciiLine(bin: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = bin.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
        }
    }

    private fun readFully(bin: BufferedInputStream, dst: ByteArray, offset: Int, len: Int): Boolean {
        var readTotal = 0
        while (readTotal < len) {
            val r = bin.read(dst, offset + readTotal, len - readTotal)
            if (r == -1) return false
            readTotal += r
        }
        return true
    }

    private fun extractControlTrack(sdp: String, baseUrl: String): String {
        val lines = sdp.lines()
        var inVideo = false
        for (line in lines) {
            val t = line.trim()
            if (t.startsWith("m=video")) inVideo = true
            else if (t.startsWith("m=")) inVideo = false
            else if (inVideo && t.startsWith("a=control:")) {
                val ctrl = t.removePrefix("a=control:").trim()
                return if (ctrl.startsWith("rtsp://")) ctrl
                else baseUrl.substringBefore('?').trimEnd('/') + "/" + ctrl.trimStart('/')
            }
        }
        return baseUrl
    }

    private fun setupAny(sdp: String, url: String, transport: String, out: java.io.OutputStream, read: () -> String): String {
        val ctrl = sdp.lines().map { it.trim() }.lastOrNull { it.startsWith("a=control:") }
            ?.removePrefix("a=control:")?.trim().orEmpty()
        val base = sdp.lines().firstOrNull { it.startsWith("Content-Base:", true) }?.substringAfter(':')?.trim()
        val urls = listOfNotNull(
            ctrl.takeIf { it.startsWith("rtsp://") },
            base?.let { it.trimEnd('/') + "/" + ctrl },
            url + "/" + ctrl,
            extractControlTrack(sdp, url),
            url
        ).map { it.removeSuffix("/*").removeSuffix("*") }.distinct()
        var status = ""
        urls.forEachIndexed { n, u ->
            sendRtsp(out, "SETUP $u RTSP/1.0\r\nCSeq: ${3 + n}\r\nTransport: $transport\r\nUser-Agent: SQ13Pro/1.0\r\n\r\n", "SETUP $u")
            val r = read()
            if (r.startsWith("RTSP/1.0 200")) return r
            status = r.lineSequence().firstOrNull().orEmpty()
            onLog(LogDirection.WARN, "RTSP", "SETUP $u -> $status", sdp.replace("\r\n", " | ").take(400))
        }
        throw IllegalStateException("RTSP SETUP ditolak: $status")
    }

    private fun extractSession(response: String): String {
        for (line in response.lines()) {
            if (line.startsWith("Session:", ignoreCase = true)) {
                return line.substringAfter(':').trim().substringBefore(';').trim()
            }
        }
        return ""
    }
}
