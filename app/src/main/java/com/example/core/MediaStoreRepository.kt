package com.example.core

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Zero-permission MediaStore repository compatible with Android 7 (API 24) through Android 16 (API 36/37).
 * Saves camera snapshots to Pictures/SQ13 Cam and downloaded videos to Movies/SQ13 Cam.
 */
class MediaStoreRepository(
    private val context: Context,
    private val networkManager: WifiNetworkManager
) {
    private val albumFolder = "SQ13 Cam"

    suspend fun saveBitmapSnapshot(bitmap: Bitmap): Result<Uri> = withContext(Dispatchers.IO) {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val filename = "SQ11_$timestamp.jpg"
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$albumFolder")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext Result.failure(IllegalStateException("Gagal membuat entri MediaStore"))
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                } ?: return@withContext Result.failure(IllegalStateException("Gagal membuka stream output"))

                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                Result.success(uri)
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), albumFolder)
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, filename)
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                Result.success(Uri.fromFile(file))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadCameraFile(
        item: CameraMediaItem,
        onProgress: (Float) -> Unit
    ): Result<Uri> = withContext(Dispatchers.IO) {
        val url = item.downloadUrl ?: return@withContext Result.failure(IllegalArgumentException("URL unduhan tidak tersedia"))
        try {
            val conn = if (url.startsWith("file:")) java.net.URL(url).openConnection() else networkManager.openBoundHttpConnection(url, timeoutMs = 10_000)
            if (conn is java.net.HttpURLConnection && conn.responseCode !in 200..299) {
                (conn as? java.net.HttpURLConnection)?.disconnect()
                return@withContext Result.failure(IllegalStateException("Unduhan HTTP gagal"))
            }
            val total = conn.contentLength.toLong().coerceAtLeast(1L)
            val mime = when {
                item.name.endsWith(".avi", true) -> "video/x-msvideo"
                item.name.endsWith(".mov", true) -> "video/quicktime"
                item.name.endsWith(".mp4", true) -> "video/mp4"
                else -> "image/jpeg"
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val collection = if (item.isVideo) {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                } else {
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }
                val relDir = if (item.isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "$relDir/$albumFolder")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(collection, values)
                    ?: run {
                        (conn as? java.net.HttpURLConnection)?.disconnect()
                        return@withContext Result.failure(IllegalStateException("Gagal membuat berkas MediaStore"))
                    }
                conn.inputStream.use { inp ->
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        val buf = ByteArray(16 * 1024)
                        var copied = 0L
                        while (true) {
                            val r = inp.read(buf)
                            if (r == -1) break
                            out.write(buf, 0, r)
                            copied += r
                            onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
                (conn as? java.net.HttpURLConnection)?.disconnect()
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                Result.success(uri)
            } else {
                val baseType = if (item.isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                val dir = File(context.getExternalFilesDir(baseType), albumFolder)
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, item.name)
                conn.inputStream.use { inp ->
                    FileOutputStream(file).use { out ->
                        val buf = ByteArray(16 * 1024)
                        var copied = 0L
                        while (true) {
                            val r = inp.read(buf)
                            if (r == -1) break
                            out.write(buf, 0, r)
                            copied += r
                            onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
                (conn as? java.net.HttpURLConnection)?.disconnect()
                Result.success(Uri.fromFile(file))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loadSavedLocalMedia(): List<LocalMediaItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<LocalMediaItem>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            queryMediaStore(
                uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                isVideo = false,
                out = items
            )
            queryMediaStore(
                uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                isVideo = true,
                out = items
            )
        } else {
            val picDir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), albumFolder)
            picDir.listFiles()?.forEachIndexed { idx, file ->
                items.add(
                    LocalMediaItem(
                        id = idx.toLong(),
                        uri = Uri.fromFile(file),
                        name = file.name,
                        isVideo = false,
                        sizeBytes = file.length(),
                        dateAddedSec = file.lastModified() / 1000L
                    )
                )
            }
            val movDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), albumFolder)
            movDir.listFiles()?.forEachIndexed { idx, file ->
                items.add(
                    LocalMediaItem(
                        id = 10_000L + idx,
                        uri = Uri.fromFile(file),
                        name = file.name,
                        isVideo = true,
                        sizeBytes = file.length(),
                        dateAddedSec = file.lastModified() / 1000L
                    )
                )
            }
        }
        items.sortedByDescending { it.dateAddedSec }
    }

    private fun queryMediaStore(uri: Uri, isVideo: Boolean, out: MutableList<LocalMediaItem>) {
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_ADDED)
            if (isVideo) add(MediaStore.Video.Media.DURATION)
        }.toTypedArray()

        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val args = arrayOf("%$albumFolder%")
        val sort = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

        try {
            context.contentResolver.query(uri, projection, selection, args, sort)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val durCol = if (isVideo) cursor.getColumnIndex(MediaStore.Video.Media.DURATION) else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val itemUri = ContentUris.withAppendedId(uri, id)
                    out.add(
                        LocalMediaItem(
                            id = id,
                            uri = itemUri,
                            name = cursor.getString(nameCol) ?: "SQ11_media",
                            isVideo = isVideo,
                            sizeBytes = cursor.getLong(sizeCol),
                            dateAddedSec = cursor.getLong(dateCol),
                            durationMs = if (durCol >= 0) cursor.getLong(durCol) else 0L
                        )
                    )
                }
            }
        } catch (_: Exception) { }
    }

    suspend fun deleteLocalMedia(item: LocalMediaItem): Boolean = withContext(Dispatchers.IO) {
        try {
            if (item.uri.scheme == "file") {
                File(item.uri.path ?: return@withContext false).delete()
            } else {
                context.contentResolver.delete(item.uri, null, null) > 0
            }
        } catch (_: Exception) {
            false
        }
    }
}
