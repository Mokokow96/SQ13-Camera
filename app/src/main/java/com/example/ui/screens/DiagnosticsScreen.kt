package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.HostScanResult
import com.example.core.LogDirection
import com.example.core.LogEntry
import com.example.core.NetworkInfo
import com.example.core.StreamTelemetry
import com.example.ui.components.HudMetricChip
import com.example.ui.components.LatencySparkline
import com.example.ui.components.ProSectionCard
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    telemetry: StreamTelemetry,
    networkInfo: NetworkInfo,
    scanResults: List<HostScanResult>,
    isScanning: Boolean,
    logs: List<LogEntry>,
    onRunScan: () -> Unit,
    onSelectHostIp: (String) -> Unit,
    onClearLogs: () -> Unit,
    onExportLogs: () -> String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(
                    text = "Diagnostik & Konsol Protokol",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Telemetri real-time, pemindai port GPCV4247 & log hex GPSOCKET",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Live Latency Sparkline Card
            ProSectionCard(
                title = "Telemetri Streaming",
                icon = Icons.Filled.NetworkCheck,
                trailing = {
                    Text(
                        text = telemetry.activeCodec,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            ) {
                LatencySparkline(
                    samples = telemetry.latencyHistory,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(86.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.background)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                        .padding(6.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HudMetricChip("LATENSI", if (telemetry.isStreaming) "${telemetry.latencyMs}ms" else "—", modifier = Modifier.weight(1f))
                    HudMetricChip("FRAME", "${telemetry.receivedFrames}", modifier = Modifier.weight(1f))
                    HudMetricChip("DROP", "${telemetry.droppedFrames}", modifier = Modifier.weight(1f))
                    HudMetricChip("FPS", if (telemetry.isStreaming) String.format(Locale.US, "%.1f", telemetry.fps) else "—", modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Wi-Fi: ${networkInfo.ssid ?: "Tidak terbaca"} · IP HP: ${networkInfo.localIp ?: "—"} · " +
                        "Gateway: ${networkInfo.gatewayIp ?: "—"} · RSSI: ${networkInfo.rssiDbm?.let { "$it dBm" } ?: "—"} · " +
                        "Link: ${networkInfo.linkSpeedMbps?.let { "$it Mbps" } ?: "—"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Subnet & Port Auto-Scanner
            ProSectionCard(title = "Pemindai Subnet & Port SQ11", icon = Icons.Filled.Radar) {
                Button(
                    onClick = onRunScan,
                    enabled = !isScanning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("diag_scan_button")
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Memindai 8081, 8080, 8090, 554, 80...")
                    } else {
                        Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pindai Semua IP Umum GPCV4247")
                    }
                }

                if (scanResults.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    scanResults.forEach { host ->
                        val openList = host.openPorts.filter { it.isOpen }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                if (host.isLikelyCamera) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = host.ip,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (host.isLikelyCamera) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (openList.isEmpty()) {
                                            "Tidak ada port terbuka"
                                        } else {
                                            openList.joinToString(" · ") { "${it.port} (${it.rttMs}ms)" }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (host.isLikelyCamera) {
                                    OutlinedButton(onClick = { onSelectHostIp(host.ip) }) {
                                        Text("Pakai")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Raw TX/RX Packet Terminal
            ProSectionCard(
                title = "Konsol Paket GPSOCKET / RTSP",
                icon = Icons.Filled.Terminal,
                trailing = {
                    Row {
                        IconButton(onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("SQ11 Pro Logs", onExportLogs()))
                        }) {
                            Icon(
                                Icons.Filled.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy_log),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onClearLogs) {
                            Icon(
                                Icons.Filled.DeleteSweep,
                                contentDescription = stringResource(R.string.cd_clear_log),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.background)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    if (logs.isEmpty()) {
                        Text(
                            text = "Menunggu aktivitas paket...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            logs.asReversed().forEach { entry ->
                                val dirColor = when (entry.direction) {
                                    LogDirection.TX -> MaterialTheme.colorScheme.primary
                                    LogDirection.RX -> MaterialTheme.colorScheme.secondary
                                    LogDirection.WARN -> MaterialTheme.colorScheme.tertiary
                                    LogDirection.ERROR -> MaterialTheme.colorScheme.error
                                    LogDirection.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Text(
                                    text = buildString {
                                        append("[${entry.timestamp}] ${entry.direction.name} ${entry.tag}: ${entry.message}")
                                        if (!entry.hexPreview.isNullOrBlank()) {
                                            append("\n  HEX: ${entry.hexPreview}")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = dirColor
                                )
                            }
                        }
                    }
                }
            }

            // Technical Improvement Matrix vs Sports DV
            ProSectionCard(title = "Peningkatan vs Sports DV Bawaan", icon = Icons.Filled.CompareArrows) {
                ComparisonRow("Android 16 Wi-Fi", "Gagal/drop saat seluler aktif", "Network Binding + Nearby Wi-Fi/LAN")
                ComparisonRow("Latensi Video", "Buffer lambat / lag 1–3 detik", "RFC 2435 UDP + drop-late + inBitmap pool")
                ComparisonRow("Stabilitas", "Sering force close & blank screen", "Mutex socket, auto-reconnect & fallback")
                ComparisonRow("Penyimpanan", "Izin storage lawas diblokir OS baru", "Scoped MediaStore (Android 7–16)")
                ComparisonRow("Privasi & UI", "Tampilan kuno, iklan & tracking", "Dark Pro Cinema UI, 100% lokal bebas iklan")
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ComparisonRow(aspect: String, oldWay: String, newWay: String) {
    Column(modifier = Modifier.padding(vertical = 5.dp)) {
        Text(text = aspect, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(text = "Sports DV: $oldWay", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error.copy(alpha = 0.85f))
        Text(text = "SQ11 Pro: $newWay", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
}
