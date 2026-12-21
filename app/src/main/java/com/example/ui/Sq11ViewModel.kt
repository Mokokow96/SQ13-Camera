package com.example.ui

import com.example.core.GpSocketCodec
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
            "SQ13 Pro siap · ${networkManager.networkInfo.value.androidVersionLabel} · Engine GPCV4247 aktif",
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
        // Otomatis: begitu HP tersambung Wi-Fi, cari kamera sendiri
        viewModelScope.launch {
            delay(1200)
            networkManager.networkInfo.map { it.isWifiConnected }.distinctUntilChanged().collect { wifi ->
                if (wifi && _connectionState.value == ConnectionState.Disconnected) scanAndAutoConnect()
            }
        }
    }

    private val store = application.getSharedPreferences("sq13", 0)
    private val _cardGb = MutableStateFlow(store.getInt("cardGb", 32))
    val cardGb: StateFlow<Int> = _cardGb.asStateFlow()

    private val _playing = MutableStateFlow<CameraMediaItem?>(null)
    val playing: StateFlow<CameraMediaItem?> = _playing.asStateFlow()

    private val _photo = MutableStateFlow<Bitmap?>(null)
    val photo: StateFlow<Bitmap?> = _photo.asStateFlow()
    fun closePhoto() { _photo.value = null }

    private fun viewPhoto(item: CameraMediaItem) {
        viewModelScope.launch {
            emitToast("Memuat foto...")
            val tmp = java.io.File(getApplication<Application>().cacheDir, item.name)
            val ok = socketClient.downloadRaw(item.index, tmp)
            _photo.value = if (ok) android.graphics.BitmapFactory.decodeFile(tmp.path) else null
            if (_photo.value == null) emitToast("Foto gagal dimuat")
        }
    }

    /** Streaming video dari kartu SD tanpa mengunduh. */
    fun playSdItem(item: CameraMediaItem) {
        if (!item.isVideo) return viewPhoto(item)
        val host = (_connectionState.value as? ConnectionState.Connected)?.host
        if (host == null || !socketClient.isConnected || item.index < 0 || _cameraStatus.value.isRecording) {
            emitToast("Putar hanya bisa saat kamera tersambung dan tidak merekam")
            return
        }
        viewModelScope.launch {
            streamEngine.stopStream()
            socketClient.sendCommand(GpSocketCodec.buildSetMode(GpSocketCodec.MODE_PLAYBACK), "SetMode(PLAYBACK)")
            val arg = byteArrayOf(item.index.toByte(), (item.index shr 8).toByte())
            val ok = socketClient.sendCommand(GpSocketCodec.buildCommand(GpSocketCodec.MODE_PLAYBACK, GpSocketCodec.CMD_PLAYBACK_START, arg), "PlaybackStart(${item.index})").getOrNull()?.isAck == true
            if (!ok) {
                emitToast("Kamera menolak memutar video ini")
                connectToCamera(host)
                return@launch
            }
            _playing.value = item
            val cfg = _settings.value
            streamEngine.startStream(host, cfg.streamPort, cfg.altStreamPort, cfg.protocolProfile, cfg.transport,
                com.example.core.BufferPolicy.STABLE, onConnected = { _, _ -> },
                onFailed = { emitToast("Pemutaran selesai atau terputus") })
        }
    }

    fun pausePlayback() {
        viewModelScope.launch {
            socketClient.sendCommand(GpSocketCodec.buildCommand(GpSocketCodec.MODE_PLAYBACK, GpSocketCodec.CMD_PLAYBACK_PAUSE), "PlaybackPause()")
        }
    }

    fun stopPlayback() {
        _playing.value = null
        streamEngine.stopStream()
        viewModelScope.launch {
            socketClient.sendCommand(GpSocketCodec.buildCommand(GpSocketCodec.MODE_PLAYBACK, GpSocketCodec.CMD_PLAYBACK_STOP, byteArrayOf('A'.code.toByte())), "PlaybackStop()")
            connectToCamera()
        }
    }

    fun cycleCardSize() {
        val sizes = listOf(4, 8, 16, 32, 64, 128)
        _cardGb.value = sizes[(sizes.indexOf(_cardGb.value) + 1) % sizes.size]
        store.edit().putInt("cardGb", _cardGb.value).apply()
    }

    fun toggleInfrared() {
        val keys = Regex("""\bIR\b|infra|night|led""", RegexOption.IGNORE_CASE)
        val item = _remoteMenuOptions.value.firstOrNull { keys.containsMatchIn(it.name) && it.options.size > 1 }
        val id = item?.id?.let { if (it.startsWith("0x")) it.drop(2).toIntOrNull(16) else it.toIntOrNull() }
        if (item == null || id == null) {
            emitToast("Firmware kamera tidak menyediakan kontrol IR lewat Wi-Fi. Gunakan tombol di kamera.")
            return
        }
        val on = !_cameraStatus.value.irNightVision
        val off = item.options.firstOrNull { it.second.contains("off", true) } ?: item.options.first()
        val value = (if (on) item.options.first { it != off } else off).first
        val v = if (value.startsWith("0x")) value.drop(2).toIntOrNull(16) else value.toIntOrNull()
        viewModelScope.launch {
            val ok = v != null && socketClient.sendCommand(GpSocketCodec.buildSetMenuParam(id, 1).let {
                // format GoPlus: ID(4) + panjang(1) + nilai(1)
                GpSocketCodec.buildCommand(GpSocketCodec.MODE_MENU, GpSocketCodec.CMD_MENU_SET_PARAMETER,
                    it.copyOfRange(14, 18) + byteArrayOf(1, v.toByte()))
            }, "SetIR($on)").getOrNull()?.isAck == true
            if (ok) _cameraStatus.update { it.copy(irNightVision = on) }
            emitToast(if (ok) "Inframerah ${if (on) "menyala" else "mati"}" else "Kamera menolak perintah IR")
        }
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
            if (socketClient.isConnected && !_cameraStatus.value.isRecording) loadCameraSdMedia()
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
                appendLog(LogDirection.WARN, "SCAN", "Tidak ada kamera SQ13 terdeteksi. Periksa koneksi Wi-Fi kamera.", null)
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
                socketClient.detectFraming(host, cfg.controlPort)
            }

            if (controlConnected) {
                _connectionState.value = ConnectionState.Connecting(host, "Menyiapkan preview & parameter...")
                socketClient.prepareLivePreview()
                val (status, _) = socketClient.queryStatus(_cameraStatus.value)
                applyStatus(status)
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
        _playing.value = null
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

    private fun applyStatus(new: CameraStatus) {
        val was = _cameraStatus.value.isRecording
        _cameraStatus.value = new.copy(recordingSeconds = if (was && new.isRecording) _cameraStatus.value.recordingSeconds else 0L)
        if (new.isRecording && recTimerJob?.isActive != true) startRecordingTimer()
        if (!new.isRecording) recTimerJob?.cancel()
    }

    private fun startStatusPolling() {
        statusPollJob?.cancel()
        statusPollJob = viewModelScope.launch {
            var misses = 0
            while (isActive && socketClient.isConnected) {
                delay(4500)
                // Status rekam selalu mengikuti kamera, bukan tebakan aplikasi
                val (updated, rtt) = socketClient.queryStatus(_cameraStatus.value)
                if (rtt != null) applyStatus(updated)
                misses = if (rtt == null) misses + 1 else 0
                if (misses >= 3 && _settings.value.autoReconnect) {
                    connectToCamera()
                    break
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
            emitToast("Hubungkan ke kamera SQ13 terlebih dahulu")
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
            emitToast("Hubungkan ke kamera SQ13 terlebih dahulu")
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
                    appendLog(LogDirection.INFO, "MEDIA", "Snapshot disimpan ke Pictures/SQ13 Cam", null)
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
        val item = _remoteMenuOptions.value.firstOrNull { it.name.contains("format", true) }
        val id = item?.id?.removePrefix("0x")?.toIntOrNull(if (item.id.startsWith("0x")) 16 else 10)
        if (!socketClient.isConnected || id == null) {
            emitToast("Menu Format tidak tersedia dari kamera ini")
            return
        }
        viewModelScope.launch {
            val ok = socketClient.sendCommand(GpSocketCodec.buildSetMenuParam(id, 0), "Format", timeoutMs = 15000).getOrNull()?.isAck == true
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
            _cameraStatus.update { it.copy(sdCardMounted = if (list.isNotEmpty()) true else it.sdCardMounted) }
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
            val source = if (item.downloadUrl?.startsWith("gp:") == true) {
                val tmp = java.io.File(getApplication<Application>().cacheDir, item.name)
                if (socketClient.downloadRaw(item.index, tmp)) item.copy(downloadUrl = tmp.toURI().toString()) else item.copy(downloadUrl = null)
            } else item
            val result = mediaRepository.downloadCameraFile(source) { progress ->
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
            val ok = socketClient.deleteFile(if (item.index >= 0) item.index else index)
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
