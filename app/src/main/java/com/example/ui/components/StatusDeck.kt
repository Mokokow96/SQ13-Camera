package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.core.CameraMediaItem
import com.example.core.CameraStatus
import com.example.ui.theme.*

/** Baterai, ruang kartu SD, sisa menit rekam, dan inframerah. */
@Composable
fun StatusDeck(status: CameraStatus, files: List<CameraMediaItem>, cardGb: Int, onCard: () -> Unit, onIr: () -> Unit) {
    val used = files.sumOf { it.sizeBytes }
    val total = cardGb * 1_000_000_000L
    val free = (total - used).coerceAtLeast(0)
    // Perkiraan bitrate: 1080p sekitar 100 MB/menit, 720p sekitar 60 MB/menit
    val perMin = if (status.resolution.startsWith("720")) 60_000_000L else 100_000_000L
    val bar by animateFloatAsState((used.toFloat() / total).coerceIn(0f, 1f), label = "sd")
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(24.dp)).background(CarbonSurface).padding(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val bat = status.batteryPercent?.let { "Baterai ${it / 25}/4" } ?: "Baterai --"
            Text(bat + if (status.isCharging) " ⚡" else "", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            val left = status.remainSeconds?.let { "${it / 60} menit tersisa" }
            Text(left ?: if (files.isEmpty()) "Sisa waktu --" else "± ${free / perMin} menit tersisa", color = ElectricCyan)
        }
        LinearProgressIndicator(progress = { bar }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), color = ElectricCyan)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val info = if (files.isEmpty()) "Kartu $cardGb GB" else "Sisa ±%.1f dari %d GB".format(free / 1e9, cardGb)
            Text("$info (ubah)", color = TextSecondary, modifier = Modifier.clickable(onClick = onCard).padding(8.dp))
            Text(if (status.irNightVision) "IR: ON" else "IR: OFF", color = if (status.irNightVision) CinemaRed else TextSecondary,
                modifier = Modifier.clickable(onClick = onIr).padding(8.dp))
        }
    }
}
