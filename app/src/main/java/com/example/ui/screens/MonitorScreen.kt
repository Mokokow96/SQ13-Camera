package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.CameraMode
import com.example.core.CameraSettingsConfig
import com.example.core.CameraStatus
import com.example.core.ConnectionState
import com.example.core.GridMode
import com.example.core.NetworkInfo
import com.example.core.StreamTelemetry
import com.example.ui.components.CinemaShutterButton
import com.example.ui.components.CompositionGridOverlay
import com.example.ui.components.HudMetricChip
import com.example.ui.components.LowLatencyVideoSurface
import com.example.ui.components.StatusPulsePill
import com.example.ui.components.formatDuration
import java.util.Locale

@Composable
fun MonitorScreen(
    connectionState: ConnectionState,
    settings: CameraSettingsConfig,
    cameraStatus: CameraStatus,
    telemetry: StreamTelemetry,
    networkInfo: NetworkInfo,
    isFullscreen: Boolean,
    isScanning: Boolean,
    onAttachRenderer: ((Bitmap) -> Unit) -> Unit,
    onDetachRenderer: () -> Unit,
    onScanAndConnect: () -> Unit,
    onDirectConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onConnectPrefix: (String) -> Unit,
    onModeChange: (CameraMode) -> Unit,
    onShutterPressed: () -> Unit,
    onLocalSnapshot: () -> Unit,
    onCycleGrid: () -> Unit,
    onToggleFlipH: () -> Unit,
    onToggleFlipV: () -> Unit,
    onRotate90: () -> Unit,
    onToggleAudio: () -> Unit,
    onSyncClock: () -> Unit,
    onToggleFullscreen: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var cropToFill by remember { mutableStateOf(false) }

    val isConnected = connectionState is ConnectionState.Connected
    val isStreaming = telemetry.isStreaming

    if (isFullscreen) {
        BackHandler { onToggleFullscreen(false) }
        FullscreenViewfinderOverlay(
            connectionState = connectionState,
            settings = settings,
            cameraStatus = cameraStatus,
            telemetry = telemetry,
            zoomScale = zoomScale,
            cropToFill = cropToFill,
            onZoomChange = { zoomScale = it },
            onToggleCrop = { cropToFill = !cropToFill },
            onAttachRenderer = onAttachRenderer,
            onDetachRenderer = onDetachRenderer,
            onCycleGrid = onCycleGrid,
            onToggleAudio = onToggleAudio,
            onLocalSnapshot = onLocalSnapshot,
            onShutterPressed = onShutterPressed,
            onExitFullscreen = { onToggleFullscreen(false) },
            modifier = modifier
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 720.dp)) {
            // Top Pro Status Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SQ13 Pro",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Generalplus GPCV4247 · ${networkInfo.androidVersionLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                when (connectionState) {
                    is ConnectionState.Connected -> StatusPulsePill(
                        label = if (cameraStatus.isRecording) "REC" else "ONLINE",
                        dotColor = if (cameraStatus.isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                        pulsing = true
                    )
                    is ConnectionState.Scanning, is ConnectionState.Connecting -> StatusPulsePill(
                        label = "SYNC",
                        dotColor = MaterialTheme.colorScheme.tertiary,
                        pulsing = true
                    )
                    is ConnectionState.Error -> StatusPulsePill(
                        label = "RETRY",
                        dotColor = MaterialTheme.colorScheme.error,
                        pulsing = false
                    )
                    ConnectionState.Disconnected -> StatusPulsePill(
                        label = "STANDBY",
                        dotColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        pulsing = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Viewfinder Stage
            val borderColor = if (cameraStatus.isRecording) {
                MaterialTheme.colorScheme.error
            } else if (isConnected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outline
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(MaterialTheme.shapes.large)
                    .background(Color.Black)
                    .border(if (cameraStatus.isRecording) 2.dp else 1.dp, borderColor, MaterialTheme.shapes.large)
                    .pointerInput(isStreaming) {
                        if (isStreaming) {
                            detectTransformGestures { _, _, zoom, _ ->
                                zoomScale = (zoomScale * zoom).coerceIn(1f, 4f)
                            }
                        }
                    }
                    .pointerInput(isStreaming) {
                        if (isStreaming) {
                            detectTapGestures(onDoubleTap = {
                                if (zoomScale > 1.05f) zoomScale = 1f else cropToFill = !cropToFill
                            })
                        }
                    }
            ) {
                if (isConnected) {
                    LowLatencyVideoSurface(
                        flipHorizontal = settings.flipHorizontal,
                        flipVertical = settings.flipVertical,
                        rotationDegrees = settings.rotationDegrees,
                        zoomScale = zoomScale,
                        cropToFill = cropToFill,
                        onAttachRenderer = onAttachRenderer,
                        onDetachRenderer = onDetachRenderer,
                        modifier = Modifier.fillMaxSize()
                    )
                    CompositionGridOverlay(mode = settings.gridMode)

                    // Top-left live stream pill
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPulsePill(
                            label = if (cameraStatus.isRecording) {
                                "REC ${formatDuration(cameraStatus.recordingSeconds)}"
                            } else {
                                connectionState.protocol
                            },
                            dotColor = if (cameraStatus.isRecording) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            pulsing = isStreaming || cameraStatus.isRecording
                        )
                        if (zoomScale > 1.05f) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%.1fx", zoomScale),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // Top-right hardware indicators
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        cameraStatus.batteryPercent?.let { bat ->
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.68f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = if (cameraStatus.isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                                        contentDescription = "Baterai kamera",
                                        tint = if (bat <= 20) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "$bat%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                        if (cameraStatus.sdCardMounted == true) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.68f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SdCard,
                                    contentDescription = "Kartu SD terpasang",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(6.dp)
                                        .size(14.dp)
                                )
                            }
                        }
                    }

                    // Waiting for first frame spinner
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isStreaming,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Menunggu frame video dari ${connectionState.host}...",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }

                    // Bottom-right resolution badge
                    if (telemetry.frameWidth > 0 && telemetry.frameHeight > 0) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.68f)
                        ) {
                            Text(
                                text = "${telemetry.frameWidth}×${telemetry.frameHeight}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                } else {
                    // Disconnected / Scanning / Connecting Hero Viewfinder
                    Image(
                        painter = painterResource(id = R.drawable.img_sq11_hero),
                        contentDescription = stringResource(R.string.cd_camera_hero),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.25f),
                                        Color.Black.copy(alpha = 0.78f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(16.dp)
                    ) {
                        when (connectionState) {
                            is ConnectionState.Scanning -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.primary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Memindai ${connectionState.currentTarget}...",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White
                                    )
                                }
                            }
                            is ConnectionState.Connecting -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.primary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = connectionState.stage,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White
                                    )
                                }
                            }
                            is ConnectionState.Error -> {
                                Text(
                                    text = "Gagal terhubung ke kamera",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = connectionState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.8f),
                                    maxLines = 2
                                )
                            }
                            else -> {
                                Text(
                                    text = "Siap Menghubungkan SQ13",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                                Text(
                                    text = if (networkInfo.isWifiConnected) {
                                        "Wi-Fi aktif${networkInfo.ssid?.let { ": $it" } ?: ""} · Gateway ${networkInfo.gatewayIp ?: settings.hostIp}"
                                    } else {
                                        "Sambungkan ponsel ke hotspot Wi-Fi kamera SQ13"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.82f)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Real-Time Telemetry Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val latColor = when {
                    !isStreaming -> MaterialTheme.colorScheme.onSurfaceVariant
                    telemetry.latencyMs < 75L -> MaterialTheme.colorScheme.secondary
                    telemetry.latencyMs < 150L -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.error
                }
                HudMetricChip(
                    label = "LATENSI",
                    value = if (isStreaming) "${telemetry.latencyMs}ms" else "—",
                    valueColor = latColor,
                    modifier = Modifier.weight(1f)
                )
                HudMetricChip(
                    label = "FPS",
                    value = if (isStreaming) String.format(Locale.US, "%.1f", telemetry.fps) else "—",
                    valueColor = if (isStreaming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                HudMetricChip(
                    label = "BITRATE",
                    value = if (isStreaming) "${telemetry.bitrateKbps} kbps" else "—",
                    modifier = Modifier.weight(1f)
                )
                HudMetricChip(
                    label = "DROP",
                    value = if (isStreaming) "${telemetry.droppedFrames}" else "0",
                    valueColor = if (telemetry.droppedFrames > 5) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Primary Action Panel when disconnected OR Shutter Deck when connected
            if (!isConnected) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onScanAndConnect,
                                enabled = !isScanning,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("scan_connect_button"),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isScanning) "Memindai..." else "Pindai Auto")
                            }
                            OutlinedButton(
                                onClick = onOpenWifiSettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("open_wifi_button"),
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Wi-Fi HP")
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = onDirectConnect,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("direct_connect_button"),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.primary
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sambung Langsung ke ${settings.hostIp}:${settings.streamPort}")
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "KONEKSI CEPAT PREFIX AP (ANDROID 10–16)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("SQ13", "SQ13", "SQ23", "JH-", "SportsDV", "DV-").forEach { prefix ->
                                Surface(
                                    onClick = { onConnectPrefix(prefix) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.testTag("prefix_chip_$prefix")
                                ) {
                                    Text(
                                        text = "${prefix}_*",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Active Camera Quick Tools Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickHudButton(
                        icon = Icons.Filled.GridOn,
                        label = settings.gridMode.label,
                        active = settings.gridMode != GridMode.OFF,
                        contentDesc = stringResource(R.string.cd_toggle_grid),
                        onClick = onCycleGrid
                    )
                    QuickHudButton(
                        icon = Icons.Filled.Flip,
                        label = "Flip H",
                        active = settings.flipHorizontal,
                        contentDesc = stringResource(R.string.cd_toggle_flip),
                        onClick = onToggleFlipH
                    )
                    QuickHudButton(
                        icon = Icons.Filled.Rotate90DegreesCw,
                        label = "${settings.rotationDegrees}°",
                        active = settings.rotationDegrees != 0,
                        contentDesc = stringResource(R.string.cd_toggle_rotate),
                        onClick = onRotate90
                    )
                    QuickHudButton(
                        icon = if (cameraStatus.audioEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                        label = if (cameraStatus.audioEnabled) "Mic ON" else "Muted",
                        active = cameraStatus.audioEnabled,
                        contentDesc = stringResource(R.string.cd_toggle_audio),
                        onClick = onToggleAudio
                    )
                    QuickHudButton(
                        icon = Icons.Filled.NightlightRound,
                        label = if (cameraStatus.irNightVision) "IR ON" else "IR",
                        active = cameraStatus.irNightVision,
                        contentDesc = "Flip vertikal untuk posisi terbalik",
                        onClick = onToggleFlipV
                    )
                    QuickHudButton(
                        icon = Icons.Filled.Schedule,
                        label = "Sync Jam",
                        active = false,
                        contentDesc = "Sinkronkan jam ponsel ke kamera",
                        onClick = onSyncClock
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Pro Shutter Deck
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Video / Photo mode segmented switcher
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CameraMode.entries.forEach { mode ->
                                val selected = cameraStatus.mode == mode
                                Surface(
                                    onClick = { onModeChange(mode) },
                                    shape = CircleShape,
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                    modifier = Modifier.testTag("mode_${mode.name.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (mode == CameraMode.VIDEO) Icons.Filled.Videocam else Icons.Filled.CameraAlt,
                                            contentDescription = null,
                                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            // Local Snapshot (Instant frame save to Phone)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = onLocalSnapshot,
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                        .testTag("snapshot_local_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PhotoCamera,
                                        contentDescription = stringResource(R.string.cd_snapshot_local),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Snap HP",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            CinemaShutterButton(
                                mode = cameraStatus.mode,
                                isRecording = cameraStatus.isRecording,
                                enabled = true,
                                contentDesc = if (cameraStatus.mode == CameraMode.VIDEO) {
                                    stringResource(R.string.cd_record_button)
                                } else {
                                    stringResource(R.string.cd_shutter_photo)
                                },
                                onClick = onShutterPressed
                            )

                            // Fullscreen / Disconnect pair
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    IconButton(
                                        onClick = { onToggleFullscreen(true) },
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                            .testTag("fullscreen_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Fullscreen,
                                            contentDescription = stringResource(R.string.cd_toggle_fullscreen),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Penuh",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    IconButton(
                                        onClick = onDisconnect,
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f), CircleShape)
                                            .testTag("disconnect_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.LinkOff,
                                            contentDescription = "Putuskan koneksi kamera",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Putus",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Compact Connection Spec & Tips Strip
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Wifi,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (networkInfo.isBoundToWifi) {
                                "Wi-Fi Binding Aktif (Anti-Dropout Seluler)"
                            } else {
                                "Profil ${settings.protocolProfile.label} · ${settings.transport.label}"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Target ${settings.hostIp} · Ctrl ${settings.controlPort} · Stream ${settings.streamPort} · Buffer ${settings.bufferPolicy.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun QuickHudButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    contentDesc: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun FullscreenViewfinderOverlay(
    connectionState: ConnectionState,
    settings: CameraSettingsConfig,
    cameraStatus: CameraStatus,
    telemetry: StreamTelemetry,
    zoomScale: Float,
    cropToFill: Boolean,
    onZoomChange: (Float) -> Unit,
    onToggleCrop: () -> Unit,
    onAttachRenderer: ((Bitmap) -> Unit) -> Unit,
    onDetachRenderer: () -> Unit,
    onCycleGrid: () -> Unit,
    onToggleAudio: () -> Unit,
    onLocalSnapshot: () -> Unit,
    onShutterPressed: () -> Unit,
    onExitFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    onZoomChange((zoomScale * zoom).coerceIn(1f, 4f))
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onToggleCrop() })
            }
    ) {
        LowLatencyVideoSurface(
            flipHorizontal = settings.flipHorizontal,
            flipVertical = settings.flipVertical,
            rotationDegrees = settings.rotationDegrees,
            zoomScale = zoomScale,
            cropToFill = cropToFill,
            onAttachRenderer = onAttachRenderer,
            onDetachRenderer = onDetachRenderer,
            modifier = Modifier.fillMaxSize()
        )
        CompositionGridOverlay(mode = settings.gridMode)

        // Top HUD Overlay
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPulsePill(
                    label = if (cameraStatus.isRecording) {
                        "REC ${formatDuration(cameraStatus.recordingSeconds)}"
                    } else if (connectionState is ConnectionState.Connected) {
                        "${telemetry.latencyMs}ms · ${String.format(Locale.US, "%.0f", telemetry.fps)}fps"
                    } else {
                        "OFFLINE"
                    },
                    dotColor = if (cameraStatus.isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                    pulsing = telemetry.isStreaming || cameraStatus.isRecording
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(
                    onClick = onCycleGrid,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape)
                ) {
                    Icon(Icons.Filled.GridOn, contentDescription = stringResource(R.string.cd_toggle_grid), tint = Color.White)
                }
                IconButton(
                    onClick = onToggleAudio,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape)
                ) {
                    Icon(
                        if (cameraStatus.audioEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                        contentDescription = stringResource(R.string.cd_toggle_audio),
                        tint = Color.White
                    )
                }
                IconButton(
                    onClick = onExitFullscreen,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape)
                ) {
                    Icon(Icons.Filled.CloseFullscreen, contentDescription = "Keluar layar penuh", tint = Color.White)
                }
            }
        }

        // Bottom Floating Shutter Deck
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            IconButton(
                onClick = onLocalSnapshot,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
            ) {
                Icon(Icons.Outlined.PhotoCamera, contentDescription = stringResource(R.string.cd_snapshot_local), tint = Color.White)
            }
            CinemaShutterButton(
                mode = cameraStatus.mode,
                isRecording = cameraStatus.isRecording,
                enabled = true,
                contentDesc = stringResource(R.string.cd_record_button),
                onClick = onShutterPressed
            )
            Surface(
                onClick = onToggleCrop,
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f))
            ) {
                Text(
                    text = if (cropToFill) "FILL" else "FIT",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
        }
    }
}
