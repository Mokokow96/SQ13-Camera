package com.example.core

import android.net.Uri

enum class ProtocolProfile(val label: String, val description: String) {
    AUTO("Otomatis", "Deteksi GPSOCKET + RTSP/MJPEG"),
    GPSOCKET_RTSP("GPSOCKET + RTSP", "Generalplus port 8081 & 8080 UDP"),
    HTTP_MJPEG("HTTP MJPEG", "Stream langsung port 8080 / 8090"),
    LEGACY_CGI("Legacy CGI", "Perintah HTTP /cgi-bin/command")
}

enum class StreamTransport(val label: String) {
    UDP_LOW_LATENCY("UDP Latensi Rendah"),
    TCP_STABLE("TCP Stabil")
}

enum class BufferPolicy(val label: String, val maxQueuedFrames: Int, val socketTimeoutMs: Int) {
    ULTRA_LOW("Ultra-Low (0 Frame)", 1, 2500),
    BALANCED("Seimbang (2 Frame)", 2, 4000),
    STABLE("Stabil (4 Frame)", 4, 6000)
}

enum class GridMode(val label: String) {
    OFF("Mati"),
    RULE_OF_THIRDS("Grid 3x3"),
    CROSSHAIR("Crosshair")
}

enum class CameraMode(val label: String) {
    VIDEO("Video"),
    PHOTO("Foto")
}

sealed class ConnectionState {
    data object Disconnected : ConnectionState()
    data class Scanning(val currentTarget: String) : ConnectionState()
    data class Connecting(val host: String, val stage: String) : ConnectionState()
    data class Connected(
        val host: String,
        val protocol: String,
        val streamUrl: String,
        val hasControlSocket: Boolean
    ) : ConnectionState()
    data class Error(val message: String, val host: String? = null) : ConnectionState()
}

data class CameraSettingsConfig(
    val hostIp: String = "192.168.25.1",
    val controlPort: Int = 8081,
    val streamPort: Int = 8080,
    val altStreamPort: Int = 8090,
    val protocolProfile: ProtocolProfile = ProtocolProfile.AUTO,
    val transport: StreamTransport = StreamTransport.UDP_LOW_LATENCY,
    val bufferPolicy: BufferPolicy = BufferPolicy.ULTRA_LOW,
    val autoReconnect: Boolean = true,
    val bindWifiNetwork: Boolean = true,
    val keepScreenOn: Boolean = true,
    val gridMode: GridMode = GridMode.RULE_OF_THIRDS,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val rotationDegrees: Int = 0
)

data class CameraStatus(
    val mode: CameraMode = CameraMode.VIDEO,
    val isRecording: Boolean = false,
    val recordingSeconds: Long = 0L,
    val audioEnabled: Boolean = true,
    val batteryPercent: Int? = null,
    val isCharging: Boolean = false,
    val sdCardMounted: Boolean? = null,
    val sdFreeMb: Long? = null,
    val remainSeconds: Long? = null,
    val sdTotalMb: Long? = null,
    val resolution: String = "1080P 30fps",
    val loopMinutes: Int = 3,
    val dateStamp: Boolean = true,
    val motionDetect: Boolean = false,
    val irNightVision: Boolean = false,
    val exposureValue: String = "0.0",
    val whiteBalance: String = "Auto",
    val frequencyHz: Int = 50,
    val autoPowerOffMin: Int = 3,
    val firmwareInfo: String = "GPCV4247"
)

data class StreamTelemetry(
    val fps: Float = 0f,
    val latencyMs: Long = 0L,
    val bitrateKbps: Int = 0,
    val droppedFrames: Long = 0L,
    val receivedFrames: Long = 0L,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val activeCodec: String = "—",
    val isStreaming: Boolean = false,
    val latencyHistory: List<Long> = emptyList()
)

data class NetworkInfo(
    val isWifiConnected: Boolean = false,
    val isBoundToWifi: Boolean = false,
    val ssid: String? = null,
    val localIp: String? = null,
    val gatewayIp: String? = null,
    val rssiDbm: Int? = null,
    val linkSpeedMbps: Int? = null,
    val hasInternet: Boolean = false,
    val androidVersionLabel: String = "",
    val apiLevel: Int = 0,
    val hasNearbyWifiPerm: Boolean = true,
    val hasLocalNetworkPerm: Boolean = true,
    val hasLocationPerm: Boolean = true
)

data class CameraMediaItem(
    val id: String,
    val name: String,
    val path: String,
    val isVideo: Boolean,
    val sizeBytes: Long = 0L,
    val timestampText: String = "",
    val downloadUrl: String? = null,
    val thumbnailUrl: String? = null,
    val index: Int = -1
)

data class LocalMediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val durationMs: Long = 0L
)

enum class LogDirection {
    TX, RX, INFO, WARN, ERROR
}

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val direction: LogDirection,
    val tag: String,
    val message: String,
    val hexPreview: String? = null
)

data class PortProbeResult(
    val port: Int,
    val serviceName: String,
    val isOpen: Boolean,
    val rttMs: Long? = null
)

data class HostScanResult(
    val ip: String,
    val openPorts: List<PortProbeResult>,
    val isLikelyCamera: Boolean
)

data class MenuOption(
    val id: String,
    val name: String,
    val currentValue: String,
    val options: List<Pair<String, String>>
)
