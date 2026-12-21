package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.BufferPolicy
import com.example.core.CameraMediaItem
import com.example.core.CameraMode
import com.example.core.CameraSettingsConfig
import com.example.core.CameraStatus
import com.example.core.ConnectionState
import com.example.core.GpSocketClient
import com.example.core.GridMode
import com.example.core.HostScanResult
import com.example.core.LocalMediaItem
import com.example.core.LogDirection
import com.example.core.LogEntry
import com.example.core.LowLatencyStreamEngine
import com.example.core.MediaStoreRepository
import com.example.core.MenuOption
import com.example.core.NetworkInfo
import com.example.core.PreferencesRepository
import com.example.core.ProtocolProfile
import com.example.core.StreamTelemetry
import com.example.core.StreamTransport
import com.example.core.WifiNetworkManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class AppDestination {
    MONITOR, GALLERY, SETTINGS, DIAGNOSTICS
}

class Sq11ViewModel(application: Application) : AndroidViewModel(application) {

    val networkManager = WifiNetworkManager(application)
    private val prefsRepository = PreferencesRepository(application)
    private val mediaRepository = MediaStoreRepository(application, networkManager)

    private val logIdGen = AtomicLong(1)
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val _currentTab = MutableStateFlow(AppDestination.MONITOR)
    val currentTab: StateFlow<AppDestination> = _currentTab.asStateFlow()

    private val _isFullscreen = MutableStateFlow(false)
    val isFullscreen: StateFlow<Boolean> = _isFullscreen.asStateFlow()

    private val _settings = MutableStateFlow(CameraSettingsConfig())
    val settings: StateFlow<CameraSettingsConfig> = _settings.asStateFlow()

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _cameraStatus = MutableStateFlow(CameraStatus())
    val cameraStatus: StateFlow<CameraStatus> = _cameraStatus.asStateFlow()

    private val _telemetry = MutableStateFlow(StreamTelemetry())
    val telemetry: StateFlow<StreamTelemetry> = _telemetry.asStateFlow()

    val networkInfo: StateFlow<NetworkInfo> = networkManager.networkInfo

    private val _sdMedia = MutableStateFlow<List<CameraMediaItem>>(emptyList())
    val sdMedia: StateFlow<List<CameraMediaItem>> = _sdMedia.asStateFlow()

    private val _localMedia = MutableStateFlow<List<LocalMediaItem>>(emptyList())
    val localMedia: StateFlow<List<LocalMediaItem>> = _localMedia.asStateFlow()

    private val _isLoadingSdMedia = MutableStateFlow(false)
    val isLoadingSdMedia: StateFlow<Boolean> = _isLoadingSdMedia.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress.asStateFlow()

    private val _scanResults = MutableStateFlow<List<HostScanResult>>(emptyList())
    val scanResults: StateFlow<List<HostScanResult>> = _scanResults.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _remoteMenuOptions = MutableStateFlow<List<MenuOption>>(emptyList())
    val remoteMenuOptions: StateFlow<List<MenuOption>> = _remoteMenuOptions.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    @Volatile
    private var frameConsumer: ((Bitmap) -> Unit)? = null

    private val socketClient = GpSocketClient(networkManager) { dir, tag, msg, hex ->
        appendLog(dir, tag, msg, hex)
    }

    private val streamEngine = LowLatencyStreamEngine(
        networkManager = networkManager,
        onFrame = { bmp -> frameConsumer?.invoke(bmp) },
        onTelemetry = { t -> _telemetry.value = t },
        onLog = { dir, tag, msg, hex -> appendLog(dir, tag, msg, hex) }
    )

    private var statusPollJob: Job? = null
    private var recTimerJob: Job? = null
    private var reconnectJob: Job? = null

    init {
        networkManager.startMonitoring()
        appendLog(
            LogDirection.INFO,
            "SYSTEM",
            "SQ11 Pro siap · ${networkManager.networkInfo.value.androidVersionLabel} · Engine GPCV4247 aktif",
            null
        )
        viewModelScope.launch {
            prefsRepository.settingsFlow.collect { cfg ->
                _settings.value = cfg
                if (cfg.bindWifiNetwork && networkManager.networkInfo.value.isWifiConnected) {
                    networkManager.bindToCameraWifi(true)
                }
            }
        }
        refreshLocalMedia()
    }

    fun attachFrameRenderer(consumer: (Bitmap) -> Unit) {
        frameConsumer = consumer
        streamEngine.latestFrameBitmap?.let { bmp ->
            if (!bmp.isRecycled) consumer(bmp)
        }
    }

    fun detachFrameRenderer() {
        frameConsumer = null
    }

    fun selectTab(tab: AppDestination) {
        _currentTab.value = tab
        if (tab == AppDestination.GALLERY) {
            refreshLocalMedia()
        }
    }

    fun setFullscreen(enabled: Boolean) {
        _isFullscreen.value = enabled
    }

    fun refreshPermissionsState() {
        networkManager.refreshNetworkInfo()
    }

    fun openSystemWifiPanel() {
        appendLog(LogDirection.INFO, "WIFI", "Membuka panel Wi-Fi sistem Android", null)
        networkManager.openSystemWifiSettings()
    }

    fun connectWithWifiSpecifier(ssidPrefix: String) {
        appendLog(LogDirection.INFO, "WIFI", "Meminta koneksi AP dengan awalan '$ssidPrefix'", null)
        networkManager.requestCameraWifiConnection(
            ssidPrefix = ssidPrefix,
            onConnected = {
                appendLog(LogDirection.INFO, "WIFI", "Terhubung ke AP '$it', memindai kamera...", null)
                viewModelScope.launch {
                    delay(800)
                    scanAndAutoConnect()
                }
            },
            onUnavailable = {
                appendLog(LogDirection.WARN, "WIFI", "AP '$ssidPrefix' tidak ditemukan di sekitar", null)
                emitToast("Hotspot kamera '$ssidPrefix' tidak ditemukan. Pastikan kamera menyala.")
            }
        )
    }

    fun scanAndAutoConnect() {
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            _scanResults.value = emptyList()
            val cfg = _settings.value
            if (cfg.bindWifiNetwork) {
                networkManager.bindToCameraWifi(true)
            }
            val candidates = networkManager.getCandidateGatewayIps(cfg.hostIp)
            val ports = listOf(
                cfg.controlPort to "GPSOCKET",
                cfg.streamPort to "RTSP/MJPEG",
                cfg.altStreamPort to "HTTP Stream",
                554 to "RTSP Alt",
                80 to "HTTP Web"
            )
            appendLog(LogDirection.INFO, "SCAN", "Memindai ${candidates.size} subnet kamera SQ11...", null)
            val foundList = mutableListOf<HostScanResult>()
            var matchedHost: String? = null

            for (ip in candidates) {
                _connectionState.value = ConnectionState.Scanning(ip)
                val result = socketClient.probeHost(ip, ports, timeoutMs = 450)
                foundList.add(result)
                _scanResults.value = foundList.toList()
                if (result.isLikelyCamera && matchedHost == null) {
                    matchedHost = ip
                    appendLog(
                        LogDirection.RX,
                        "SCAN",
                        "Kamera GPCV4247 ditemukan di $ip (${result.openPorts.filter { it.isOpen }.joinToString { it.port.toString() }})",
                        null
                    )
                    break
                }
            }
            _isScanning.value = false

            if (matchedHost != null) {
                updateConfig { it.copy(hostIp = matchedHost) }
                connectToCamera(matchedHost)
            } else {
                _connectionState.value = ConnectionState.Disconnected
                appendLog(LogDirection.WARN, "SCAN", "Tidak ada kamera SQ11 terdeteksi. Periksa koneksi Wi-Fi kamera.", null)
                emitToast("Kamera tidak ditemukan. Sambungkan HP ke Wi-Fi kamera terlebih dahulu.")
            }
        }
    }

    fun runDiagnosticScan() {
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            _scanResults.value = emptyList()
            val cfg = _settings.value
            if (cfg.bindWifiNetwork) networkManager.bindToCameraWifi(true)
            val candidates = networkManager.getCandidateGatewayIps(cfg.hostIp)
            val ports = listOf(
                cfg.controlPort to "GPSOCKET TCP",
                cfg.streamPort to "RTSP / HTTP",
                cfg.altStreamPort to "MJPEG Alt",
                554 to "RTSP 554",
                80 to "HTTP Config"
            )
            val found = mutableListOf<HostScanResult>()
            for (ip in candidates) {
                val res = socketClient.probeHost(ip, ports, timeoutMs = 450)
                found.add(res)
                _scanResults.value = found.toList()
            }
            _isScanning.value = false
            appendLog(LogDirection.INFO, "SCAN", "Pemindaian diagnostik selesai (${found.count { it.isLikelyCamera }} kamera)", null)
        }
    }

    fun connectToCamera(hostOverride: String? = null) {
        val cfg = _settings.value
        val host = (hostOverride ?: cfg.hostIp).trim()
        if (host.isEmpty()) {
            emitToast("IP kamera tidak boleh kosong")
            return
        }
        reconnectJob?.cancel()
        viewModelScope.launch {
            if (cfg.bindWifiNetwork) {
                networkManager.bindToCameraWifi(true)
            }
            _connectionState.value = ConnectionState.Connecting(host, "Menghubungkan kontrol GPSOCKET...")

            // Step 1: Try GPSOCKET control channel on TCP 8081 (optional for HTTP-only clones)
            val controlConnected = if (cfg.protocolProfile == ProtocolProfile.HTTP_MJPEG) {
                false
            } else {
                socketClient.connect(host, cfg.controlPort, timeoutMs = 2200)
            }

            if (controlConnected) {
                _connectionState.value = ConnectionState.Connecting(host, "Menyiapkan preview & parameter...")
                socketClient.prepareLivePreview()
                val (status, _) = socketClient.queryStatus(_cameraStatus.value)
                _cameraStatus.value = status
                viewModelScope.launch {
                    val xmlMenu = socketClient.fetchMenuXml()
                    if (xmlMenu.isNotEmpty()) {
                        _remoteMenuOptions.value = xmlMenu
                        appendLog(LogDirection.INFO, "MENU", "Berhasil memuat ${xmlMenu.size} opsi XML kamera", null)
                    }
                }
                startStatusPolling()
            }

            // Step 2: Start ultra-low-latency stream
            _connectionState.value = ConnectionState.Connecting(host, "Membuka stream video latensi rendah...")
            streamEngine.startStream(
                host = host,
                streamPort = cfg.streamPort,
                altStreamPort = cfg.altStreamPort,
                profile = cfg.protocolProfile,
                transport = cfg.transport,
                bufferPolicy = cfg.bufferPolicy,
                onConnected = { url, proto ->
                    _connectionState.value = ConnectionState.Connected(
                        host = host,
                        protocol = proto,
                        streamUrl = url,
                        hasControlSocket = controlConnected
                    )
                    emitToast("Terhubung ke $host ($proto)")
                },
                onFailed = { err ->
                    if (controlConnected) {
                        _connectionState.value = ConnectionState.Connected(
                            host = host,
                            protocol = "GPSOCKET Only",
                            streamUrl = "—",
                            hasControlSocket = true
                        )
                        emitToast("Kontrol terhubung, stream gagal: $err")
                    } else {
                        _connectionState.value = ConnectionState.Error(err, host)
                        scheduleAutoReconnect(host)
                    }
                }
            )
        }
    }

    fun disconnect() {
        reconnectJob?.cancel()
        statusPollJob?.cancel()
        recTimerJob?.cancel()
        streamEngine.stopStream()
        viewModelScope.launch {
            socketClient.disconnect()
            if (_settings.value.bindWifiNetwork) {
                networkManager.bindToCameraWifi(false)
            }
        }
        _connectionState.value = ConnectionState.Disconnected
        _cameraStatus.update { it.copy(isRecording = false, recordingSeconds = 0L) }
        appendLog(LogDirection.INFO, "SYSTEM", "Koneksi kamera diputus", null)
    }

    private fun scheduleAutoReconnect(host: String) {
        if (!_settings.value.autoReconnect) return
        reconnectJob?.cancel()
        reconnectJob = viewModelScope.launch {
            delay(4000)
            if (_connectionState.value is ConnectionState.Error) {
                appendLog(LogDirection.INFO, "RECONNECT", "Mencoba menghubungkan ulang ke $host...", null)
                connectToCamera(host)
            }
        }
    }

    private fun startStatusPolling() {
        statusPollJob?.cancel()
        statusPollJob = viewModelScope.launch {
            while (isActive && socketClient.isConnected) {
                delay(4500)
                if (!_cameraStatus.value.isRecording) {
                    val (updated, _) = socketClient.queryStatus(_cameraStatus.value)
                    _cameraStatus.value = updated
                }
            }
        }
    }

    fun setCameraMode(mode: CameraMode) {
        _cameraStatus.update { it.copy(mode = mode) }
        viewModelScope.launch {
            if (socketClient.isConnected) {
                val target = if (mode == CameraMode.PHOTO) 0x02 else 0x01
                socketClient.sendCommand(
                    com.example.core.GpSocketCodec.buildSetMode(target),
                    "SetMode(${mode.label})"
                )
            }
        }
    }

    fun onShutterPressed() {
        val status = _cameraStatus.value
        if (status.mode == CameraMode.VIDEO) {
            toggleRecording()
        } else {
            captureCameraPhoto()
        }
    }

    private fun toggleRecording() {
        val cfg = _settings.value
        val wasRecording = _cameraStatus.value.isRecording
        val connected = _connectionState.value as? ConnectionState.Connected
        if (connected == null) {
            emitToast("Hubungkan ke kamera SQ11 terlebih dahulu")
            return
        }
        viewModelScope.launch {
            val ok = socketClient.toggleRecord(
                host = connected.host,
                streamPort = cfg.streamPort,
                useCgiFallback = cfg.protocolProfile != ProtocolProfile.GPSOCKET_RTSP
            )
            if (ok) {
                val nowRec = !wasRecording
                _cameraStatus.update { it.copy(isRecording = nowRec, recordingSeconds = 0L) }
                if (nowRec) {
                    startRecordingTimer()
                    emitToast("Perekaman dimulai")
                } else {
                    recTimerJob?.cancel()
                    emitToast("Perekaman dihentikan")
                }
            } else {
                emitToast("Gagal mengirim perintah rekam ke kamera")
            }
        }
    }

    private fun captureCameraPhoto() {
        val cfg = _settings.value
        val connected = _connectionState.value as? ConnectionState.Connected
        if (connected == null) {
            emitToast("Hubungkan ke kamera SQ11 terlebih dahulu")
            return
        }
        viewModelScope.launch {
            val ok = socketClient.capturePhoto(
                host = connected.host,
                streamPort = cfg.streamPort,
                useCgiFallback = cfg.protocolProfile != ProtocolProfile.GPSOCKET_RTSP
            )
            emitToast(if (ok) "Foto disimpan ke Kartu SD kamera" else "Gagal mengambil foto di kamera")
        }
    }

    fun saveLocalSnapshot() {
        val frame = streamEngine.latestFrameBitmap
        if (frame == null || frame.isRecycled) {
            emitToast("Belum ada frame video aktif untuk disimpan")
            return
        }
        viewModelScope.launch {
            val copy = frame.copy(Bitmap.Config.ARGB_8888, false)
            val result = mediaRepository.saveBitmapSnapshot(copy)
            result.fold(
                onSuccess = {
                    appendLog(LogDirection.INFO, "MEDIA", "Snapshot disimpan ke Pictures/SQ11 Cam", null)
                    emitToast("Snapshot tersimpan di Galeri HP")
                    refreshLocalMedia()
                },
                onFailure = { err ->
                    appendLog(LogDirection.ERROR, "MEDIA", "Gagal simpan snapshot: ${err.message}", null)
                    emitToast("Gagal menyimpan snapshot: ${err.message}")
                }
            )
        }
    }

    fun toggleAudio() {
        val next = !_cameraStatus.value.audioEnabled
        _cameraStatus.update { it.copy(audioEnabled = next) }
        viewModelScope.launch {
            if (socketClient.isConnected) {
                socketClient.setAudioEnabled(next)
            }
        }
    }

    fun cycleGridMode() {
        val modes = GridMode.entries
        val next = modes[(modes.indexOf(_settings.value.gridMode) + 1) % modes.size]
        updateConfig { it.copy(gridMode = next) }
    }

    fun toggleFlipHorizontal() {
        updateConfig { it.copy(flipHorizontal = !it.flipHorizontal) }
    }

    fun toggleFlipVertical() {
        updateConfig { it.copy(flipVertical = !it.flipVertical) }
    }

    fun rotateView90() {
        updateConfig { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) }
    }

    fun syncCameraClock() {
        if (!socketClient.isConnected) {
            emitToast("Memerlukan koneksi control socket (GPSOCKET 8081)")
            return
        }
        viewModelScope.launch {
            val ok = socketClient.syncTime()
            emitToast(if (ok) "Jam kamera berhasil disinkronkan" else "Gagal menyinkronkan jam")
        }
    }

    fun setCameraMenuSetting(menuId: Int, valueIndex: Int, label: String, onLocalUpdate: (CameraStatus) -> CameraStatus) {
        _cameraStatus.update(onLocalUpdate)
        if (!socketClient.isConnected) return
        viewModelScope.launch {
            val ok = socketClient.setMenuParameter(menuId, valueIndex, label)
            if (ok) emitToast("$label diperbarui")
        }
    }

    fun formatSdCard() {
        if (!socketClient.isConnected) {
            emitToast("Kamera belum terhubung ke port GPSOCKET 8081")
            return
        }
        viewModelScope.launch {
            val ok = socketClient.formatSdCard()
            emitToast(if (ok) "Kartu SD berhasil diformat" else "Gagal memformat kartu SD")
            if (ok) _sdMedia.value = emptyList()
        }
    }

    fun powerOffCamera() {
        if (!socketClient.isConnected) {
            emitToast("Kamera belum terhubung")
            return
        }
        viewModelScope.launch {
            socketClient.powerOff()
            emitToast("Perintah matikan kamera dikirim")
            disconnect()
        }
    }

    fun loadCameraSdMedia() {
        val cfg = _settings.value
        val host = (_connectionState.value as? ConnectionState.Connected)?.host ?: cfg.hostIp
        viewModelScope.launch {
            _isLoadingSdMedia.value = true
            val list = socketClient.fetchFileList(host, cfg.streamPort)
            _sdMedia.value = list
            _isLoadingSdMedia.value = false
            if (list.isEmpty()) {
                appendLog(LogDirection.INFO, "SD", "Tidak ada berkas ditemukan atau kamera belum terhubung", null)
            }
        }
    }

    fun downloadMediaItem(item: CameraMediaItem) {
        viewModelScope.launch {
            _downloadProgress.update { it + (item.id to 0.01f) }
            val result = mediaRepository.downloadCameraFile(item) { progress ->
                _downloadProgress.update { it + (item.id to progress) }
            }
            _downloadProgress.update { it - item.id }
            result.fold(
                onSuccess = {
                    emitToast("${item.name} diunduh ke Galeri HP")
                    refreshLocalMedia()
                },
                onFailure = { e ->
                    emitToast("Gagal mengunduh ${item.name}: ${e.message}")
                }
            )
        }
    }

    fun deleteSdMediaItem(index: Int, item: CameraMediaItem) {
        viewModelScope.launch {
            val ok = socketClient.deleteFile(index)
            if (ok) {
                _sdMedia.update { it.filterNot { m -> m.id == item.id } }
                emitToast("${item.name} dihapus dari Kartu SD")
            } else {
                emitToast("Gagal menghapus berkas di kamera")
            }
        }
    }

    fun refreshLocalMedia() {
        viewModelScope.launch {
            _localMedia.value = mediaRepository.loadSavedLocalMedia()
        }
    }

    fun deleteLocalMediaItem(item: LocalMediaItem) {
        viewModelScope.launch {
            if (mediaRepository.deleteLocalMedia(item)) {
                _localMedia.update { it.filterNot { m -> m.id == item.id } }
                emitToast("${item.name} dihapus")
            }
        }
    }

    fun updateConfig(transform: (CameraSettingsConfig) -> CameraSettingsConfig) {
        viewModelScope.launch {
            prefsRepository.update(transform)
        }
    }

    fun updateBindWifi(enabled: Boolean) {
        updateConfig { it.copy(bindWifiNetwork = enabled) }
        networkManager.bindToCameraWifi(enabled)
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun exportLogsText(): String = _logs.value.joinToString("\n") { entry ->
        val hexPart = if (!entry.hexPreview.isNullOrBlank()) " | ${entry.hexPreview}" else ""
        "[${entry.timestamp}] ${entry.direction.name.padEnd(5)} ${entry.tag}: ${entry.message}$hexPart"
    }

    private fun startRecordingTimer() {
        recTimerJob?.cancel()
        recTimerJob = viewModelScope.launch {
            while (isActive && _cameraStatus.value.isRecording) {
                delay(1000)
                _cameraStatus.update { it.copy(recordingSeconds = it.recordingSeconds + 1L) }
            }
        }
    }

    private fun appendLog(dir: LogDirection, tag: String, msg: String, hex: String?) {
        val entry = LogEntry(
            id = logIdGen.getAndIncrement(),
            timestamp = timeFmt.format(Date()),
            direction = dir,
            tag = tag,
            message = msg,
            hexPreview = hex
        )
        _logs.update { current ->
            val next = current + entry
            if (next.size > 180) next.takeLast(180) else next
        }
    }

    private fun emitToast(msg: String) {
        _toastEvents.tryEmit(msg)
    }

    override fun onCleared() {
        super.onCleared()
        streamEngine.stopStream()
        networkManager.stopMonitoring()
    }
}
