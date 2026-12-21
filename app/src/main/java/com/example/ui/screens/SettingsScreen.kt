package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.BufferPolicy
import com.example.core.CameraSettingsConfig
import com.example.core.CameraStatus
import com.example.core.NetworkInfo
import com.example.core.ProtocolProfile
import com.example.core.StreamTransport
import com.example.ui.components.ProSectionCard

@Composable
fun SettingsScreen(
    settings: CameraSettingsConfig,
    cameraStatus: CameraStatus,
    networkInfo: NetworkInfo,
    isConnected: Boolean,
    onUpdateConfig: ((CameraSettingsConfig) -> CameraSettingsConfig) -> Unit,
    onToggleBindWifi: (Boolean) -> Unit,
    onRequestPermissions: () -> Unit,
    onSyncClock: () -> Unit,
    onCameraMenuChange: (menuId: Int, valueIndex: Int, label: String, (CameraStatus) -> CameraStatus) -> Unit,
    onFormatSd: () -> Unit,
    onPowerOff: () -> Unit,
    modifier: Modifier = Modifier
) {
    var ipText by remember(settings.hostIp) { mutableStateOf(settings.hostIp) }
    var ctrlPortText by remember(settings.controlPort) { mutableStateOf(settings.controlPort.toString()) }
    var streamPortText by remember(settings.streamPort) { mutableStateOf(settings.streamPort.toString()) }
    var altPortText by remember(settings.altStreamPort) { mutableStateOf(settings.altStreamPort.toString()) }
    var showFormatConfirm by remember { mutableStateOf(false) }
    var showPowerOffConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(
                    text = "Setelan Kamera & Stream",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Optimasi Generalplus GPCV4247 & kompatibilitas Android 7–16",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Streaming & Low-Latency Engine
            ProSectionCard(title = "Engine Streaming Latensi Rendah", icon = Icons.Filled.Speed) {
                Text(
                    text = "Profil Protokol",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProtocolProfile.entries.forEach { profile ->
                        SelectablePill(
                            label = profile.label,
                            selected = settings.protocolProfile == profile,
                            onClick = { onUpdateConfig { it.copy(protocolProfile = profile) } }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Transport Video",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StreamTransport.entries.forEach { mode ->
                        SelectablePill(
                            label = mode.label,
                            selected = settings.transport == mode,
                            onClick = { onUpdateConfig { it.copy(transport = mode) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Kebijakan Buffer",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BufferPolicy.entries.forEach { policy ->
                        SelectablePill(
                            label = policy.label,
                            selected = settings.bufferPolicy == policy,
                            onClick = { onUpdateConfig { it.copy(bufferPolicy = policy) } }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = "Auto-Reconnect",
                    subtitle = "Hubungkan ulang otomatis saat sinyal Wi-Fi kamera sempat drop",
                    checked = settings.autoReconnect,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(autoReconnect = v) } }
                )
                SettingsToggleRow(
                    title = "Layar Tetap Menyala",
                    subtitle = "Cegah layar ponsel mati saat live viewfinder terbuka",
                    checked = settings.keepScreenOn,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(keepScreenOn = v) } }
                )
            }

            // Target IP & Ports
            ProSectionCard(title = "Alamat IP & Port Kamera", icon = Icons.Filled.Router) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("192.168.25.1", "192.168.0.1", "192.168.100.1", "192.168.169.1", "192.168.1.1").forEach { preset ->
                        SelectablePill(
                            label = preset,
                            selected = ipText == preset,
                            onClick = {
                                ipText = preset
                                onUpdateConfig { it.copy(hostIp = preset) }
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = ipText,
                    onValueChange = { ipText = it },
                    label = { Text("Host IP Kamera") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_ip_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ctrlPortText,
                        onValueChange = { ctrlPortText = it.filter(Char::isDigit) },
                        label = { Text("GPSOCKET") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = streamPortText,
                        onValueChange = { streamPortText = it.filter(Char::isDigit) },
                        label = { Text("Stream") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = altPortText,
                        onValueChange = { altPortText = it.filter(Char::isDigit) },
                        label = { Text("Alt HTTP") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        onUpdateConfig {
                            it.copy(
                                hostIp = ipText.trim().ifEmpty { "192.168.25.1" },
                                controlPort = ctrlPortText.toIntOrNull() ?: 8081,
                                streamPort = streamPortText.toIntOrNull() ?: 8080,
                                altStreamPort = altPortText.toIntOrNull() ?: 8090
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_network_button")
                ) {
                    Text("Simpan Konfigurasi Jaringan")
                }
            }

            // Camera Hardware Menu (GPSOCKET Mode 0x04)
            ProSectionCard(
                title = "Kontrol Perangkat Keras SQ13",
                icon = Icons.Filled.Tune,
                trailing = {
                    Text(
                        text = if (isConnected) "ONLINE" else "OFFLINE",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isConnected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            ) {
                Text("Resolusi Video", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("1080P 30fps" to 0, "720P 30fps" to 1, "VGA 30fps" to 2).forEach { (res, idx) ->
                        SelectablePill(
                            label = res,
                            selected = cameraStatus.resolution == res,
                            onClick = {
                                onCameraMenuChange(0x00, idx, "Resolusi") { it.copy(resolution = res) }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Loop Recording", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1 to "1 mnt", 3 to "3 mnt", 5 to "5 mnt").forEach { (min, label) ->
                        SelectablePill(
                            label = label,
                            selected = cameraStatus.loopMinutes == min,
                            onClick = {
                                onCameraMenuChange(0x01, min, "Loop Recording") { it.copy(loopMinutes = min) }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Frekuensi Cahaya (Anti-Flicker)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(50 to "50 Hz (ID)", 60 to "60 Hz").forEach { (hz, label) ->
                        SelectablePill(
                            label = label,
                            selected = cameraStatus.frequencyHz == hz,
                            onClick = {
                                onCameraMenuChange(0x06, if (hz == 50) 0 else 1, "Frekuensi") { it.copy(frequencyHz = hz) }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                SettingsToggleRow(
                    title = "Cap Tanggal & Waktu",
                    subtitle = "Tampilkan watermark timestamp pada video rekaman SD",
                    checked = cameraStatus.dateStamp,
                    onCheckedChange = { v ->
                        onCameraMenuChange(0x02, if (v) 1 else 0, "Timestamp") { it.copy(dateStamp = v) }
                    }
                )
                SettingsToggleRow(
                    title = "Deteksi Gerak (Motion)",
                    subtitle = "Otomatis merekam saat ada gerakan di depan lensa",
                    checked = cameraStatus.motionDetect,
                    onCheckedChange = { v ->
                        onCameraMenuChange(0x03, if (v) 1 else 0, "Motion Detect") { it.copy(motionDetect = v) }
                    }
                )
                SettingsToggleRow(
                    title = "Mode Malam IR LED",
                    subtitle = "Aktifkan lampu inframerah untuk kondisi minim cahaya",
                    checked = cameraStatus.irNightVision,
                    onCheckedChange = { v ->
                        onCameraMenuChange(0x08, if (v) 1 else 0, "IR LED") { it.copy(irNightVision = v) }
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onSyncClock,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sinkronkan Jam HP ke Kamera")
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showFormatConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.tertiary),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Format SD")
                    }
                    OutlinedButton(
                        onClick = { showPowerOffConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Matikan")
                    }
                }
            }

            // Android 7-16 Compatibility Card
            ProSectionCard(title = "Kompatibilitas Android 7–16", icon = Icons.Filled.Security) {
                CompatStatusRow("Versi Sistem", networkInfo.androidVersionLabel, true)
                CompatStatusRow("Wi-Fi Binding", if (networkInfo.isBoundToWifi) "Terikat ke Wi-Fi" else "Otomatis", networkInfo.isBoundToWifi)
                CompatStatusRow(
                    "Izin Nearby Wi-Fi / LAN",
                    if (networkInfo.hasNearbyWifiPerm && networkInfo.hasLocalNetworkPerm) "Diizinkan" else "Perlu Izin",
                    networkInfo.hasNearbyWifiPerm && networkInfo.hasLocalNetworkPerm
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsToggleRow(
                    title = "Kunci Trafik ke Wi-Fi Kamera",
                    subtitle = "Wajib aktif agar data seluler 4G/5G tidak memutus koneksi lokal SQ13",
                    checked = settings.bindWifiNetwork,
                    onCheckedChange = onToggleBindWifi
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onRequestPermissions,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Periksa / Minta Izin Jaringan Lokal")
                }
            }

            // Chipset badge footer
            ProSectionCard(title = "Arsitektur Perangkat", icon = Icons.Filled.Memory) {
                Text(
                    text = "Chipset Target: Generalplus GPCV4247 (H62/SV6030)\n" +
                        "Kontrol Biner: GPSOCKET TCP Port 8081 + CGI Fallback\n" +
                        "Video Low-Latency: RTSP/UDP RFC 2435 PT=26 + HTTP MJPEG\n" +
                        "Penyimpanan Aman: Scoped MediaStore (tanpa izin galeri penuh)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showFormatConfirm) {
        AlertDialog(
            onDismissRequest = { showFormatConfirm = false },
            title = { Text("Format Kartu SD?") },
            text = { Text("Semua video dan foto di Kartu SD kamera SQ13 akan terhapus permanen.") },
            confirmButton = {
                TextButton(onClick = {
                    showFormatConfirm = false
                    onFormatSd()
                }) { Text("Format", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showFormatConfirm = false }) { Text("Batal") }
            }
        )
    }

    if (showPowerOffConfirm) {
        AlertDialog(
            onDismissRequest = { showPowerOffConfirm = false },
            title = { Text("Matikan Kamera?") },
            text = { Text("Kirim perintah Power Off ke kamera SQ13 melalui GPSOCKET?") },
            confirmButton = {
                TextButton(onClick = {
                    showPowerOffConfirm = false
                    onPowerOff()
                }) { Text("Matikan", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showPowerOffConfirm = false }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun SelectablePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

@Composable
private fun CompatStatusRow(label: String, value: String, ok: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
        )
    }
}
