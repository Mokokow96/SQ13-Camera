package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Dock navigasi mengambang: tab aktif melebar dengan animasi. */
@Composable
fun FloatingDock(items: List<Pair<String, ImageVector>>, selected: Int, onSelect: (Int) -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant, shadowElevation = 8.dp) {
            Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEachIndexed { i, (label, icon) ->
                    val on = i == selected
                    val bg by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, label = "dock")
                    val fg = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    Row(
                        Modifier.clip(CircleShape).background(bg).clickable { onSelect(i) }
                            .animateContentSize().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, contentDescription = label, tint = fg)
                        if (on) Text(label, color = fg, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun SdPlayer(
    title: String,
    attach: ((Bitmap) -> Unit) -> Unit,
    detach: () -> Unit,
    onPause: () -> Unit,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) { Text("✕ Tutup") }
                Text(title, color = Color.White)
            }
            AndroidView(
                factory = { StreamSurfaceView(it).also { v -> attach { b -> v.renderFrame(b) } } },
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
            Button(onClick = onPause, modifier = Modifier.align(Alignment.CenterHorizontally).padding(16.dp)) {
                Text("Jeda / Lanjut")
            }
        }
    }
    DisposableEffect(Unit) { onDispose { detach() } }
}
