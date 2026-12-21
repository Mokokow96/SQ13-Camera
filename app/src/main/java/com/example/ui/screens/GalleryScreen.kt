package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.CameraMediaItem
import com.example.core.LocalMediaItem
import com.example.ui.components.formatBytes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MediaFilter(val label: String) {
    ALL("Semua"), VIDEO("Video"), PHOTO("Foto")
}

@Composable
fun GalleryScreen(
    sdMedia: List<CameraMediaItem>,
    localMedia: List<LocalMediaItem>,
    isLoadingSd: Boolean,
    downloadProgress: Map<String, Float>,
    onRefreshSd: () -> Unit,
    onRefreshLocal: () -> Unit,
    onDownloadSdItem: (CameraMediaItem) -> Unit,
    onPlaySdItem: (CameraMediaItem) -> Unit = {},
    onDeleteSdItem: (Int, CameraMediaItem) -> Unit,
    onDeleteLocalItem: (LocalMediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedSource by remember { mutableIntStateOf(0) } // 0 = SD Card, 1 = Saved on Phone
    var filter by remember { mutableStateOf(MediaFilter.ALL) }
    var pendingDeleteLocal by remember { mutableStateOf<LocalMediaItem?>(null) }
    var pendingDeleteSd by remember { mutableStateOf<Pair<Int, CameraMediaItem>?>(null) }

    val filteredSd = remember(sdMedia, filter) {
        sdMedia.filter {
            when (filter) {
                MediaFilter.ALL -> true
                MediaFilter.VIDEO -> it.isVideo
                MediaFilter.PHOTO -> !it.isVideo
            }
        }
    }

    val filteredLocal = remember(localMedia, filter) {
        localMedia.filter {
            when (filter) {
                MediaFilter.ALL -> true
                MediaFilter.VIDEO -> it.isVideo
                MediaFilter.PHOTO -> !it.isVideo
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 840.dp).fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Galeri Media",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (selectedSource == 0) {
                            "${filteredSd.size} berkas di Kartu SD kamera"
                        } else {
                            "${filteredLocal.size} berkas tersimpan di ponsel"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { if (selectedSource == 0) onRefreshSd() else onRefreshLocal() },
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                        .testTag("gallery_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Source Switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SourceTabButton(
                    label = "Kartu SD Kamera",
                    icon = Icons.Filled.SdCard,
                    selected = selectedSource == 0,
                    onClick = {
                        selectedSource = 0
                        if (sdMedia.isEmpty()) onRefreshSd()
                    },
                    modifier = Modifier.weight(1f).testTag("tab_sd_card")
                )
                SourceTabButton(
                    label = "Tersimpan di HP",
                    icon = Icons.Filled.Smartphone,
                    selected = selectedSource == 1,
                    onClick = {
                        selectedSource = 1
                        onRefreshLocal()
                    },
                    modifier = Modifier.weight(1f).testTag("tab_local_media")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Filter chips
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MediaFilter.entries.forEach { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = { Text(item.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (selectedSource == 0) {
                if (isLoadingSd) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("Membaca direktori Kartu SD via GPSOCKET...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else if (filteredSd.isEmpty()) {
                    GalleryEmptyState(
                        title = "Kartu SD Belum Terbaca",
                        subtitle = "Pastikan kamera SQ13 terhubung ke port GPSOCKET 8081 lalu tekan tombol Segarkan."
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        itemsIndexed(filteredSd, key = { _, item -> item.id }) { idx, item ->
                            val progress = downloadProgress[item.id]
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (item.isVideo) Icons.Filled.Videocam else Icons.Filled.Image,
                                                contentDescription = null,
                                                tint = if (item.isVideo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${if (item.isVideo) "Video" else "Foto"} · ${formatBytes(item.sizeBytes)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (item.index >= 0) {
                                            androidx.compose.material3.FilledIconButton(onClick = { onPlaySdItem(item) }) { Text(if (item.isVideo) "▶" else "👁") }
                                        }
                                        IconButton(onClick = { onDownloadSdItem(item) }) {
                                            Icon(
                                                Icons.Filled.Download,
                                                contentDescription = stringResource(R.string.cd_download_media),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        IconButton(onClick = { pendingDeleteSd = idx to item }) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = stringResource(R.string.cd_delete_media),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    if (progress != null) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        LinearProgressIndicator(
                                            progress = { progress },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(CircleShape),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (filteredLocal.isEmpty()) {
                    GalleryEmptyState(
                        title = "Belum Ada Media Tersimpan",
                        subtitle = "Snapshot dari live viewfinder dan klip unduhan SD Card disimpan aman di folder SQ13 Cam."
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 152.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(filteredLocal, key = { it.id }) { item ->
                            val dateFmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.US) }
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.clickable {
                                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(item.uri, if (item.isVideo) "video/*" else "image/*")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { context.startActivity(viewIntent) }
                                }
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(4f / 3f)
                                            .background(Color.Black)
                                    ) {
                                        AsyncImage(
                                            model = item.uri,
                                            contentDescription = item.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (item.isVideo) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.Center)
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.65f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White)
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${dateFmt.format(Date(item.dateAddedSec * 1000L))} · ${formatBytes(item.sizeBytes)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                val share = Intent(Intent.ACTION_SEND).apply {
                                                    type = if (item.isVideo) "video/*" else "image/*"
                                                    putExtra(Intent.EXTRA_STREAM, item.uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                runCatching { context.startActivity(Intent.createChooser(share, "Bagikan media SQ13")) }
                                            }
                                        ) {
                                            Icon(
                                                Icons.Filled.Share,
                                                contentDescription = stringResource(R.string.cd_share_media),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(onClick = { pendingDeleteLocal = item }) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = stringResource(R.string.cd_delete_media),
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeleteLocal?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteLocal = null },
            title = { Text("Hapus Media?") },
            text = { Text("Berkas ${target.name} akan dihapus dari penyimpanan ponsel.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteLocalItem(target)
                    pendingDeleteLocal = null
                }) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteLocal = null }) { Text("Batal") }
            }
        )
    }

    pendingDeleteSd?.let { (idx, target) ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSd = null },
            title = { Text("Hapus dari Kartu SD?") },
            text = { Text("Berkas ${target.name} akan dihapus permanen dari Kartu SD kamera SQ11.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteSdItem(idx, target)
                    pendingDeleteSd = null
                }) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSd = null }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun SourceTabButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GalleryEmptyState(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_gallery_empty),
            contentDescription = stringResource(R.string.cd_gallery_empty),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(210.dp)
                .clip(MaterialTheme.shapes.large)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
