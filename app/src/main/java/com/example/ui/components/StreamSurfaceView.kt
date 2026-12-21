package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * High-performance low-latency SurfaceView renderer.
 * Draws decoded MJPEG/RTP Bitmap frames directly to hardware canvas without triggering Compose recomposition.
 */
class StreamSurfaceView(context: Context) : SurfaceView(context), SurfaceHolder.Callback {

    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val transformMatrix = Matrix()

    @Volatile
    private var surfaceReady = false

    @Volatile
    var flipH: Boolean = false

    @Volatile
    var flipV: Boolean = false

    @Volatile
    var rotationDeg: Int = 0

    @Volatile
    var zoomScale: Float = 1f

    @Volatile
    var cropToFill: Boolean = false

    init {
        holder.addCallback(this)
        setZOrderOnTop(false)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        surfaceReady = true
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
    }

    fun renderFrame(bitmap: Bitmap) {
        if (!surfaceReady || bitmap.isRecycled) return
        val canvas: Canvas = try {
            holder.lockHardwareCanvas() ?: holder.lockCanvas()
        } catch (_: Exception) {
            try { holder.lockCanvas() } catch (_: Exception) { null }
        } ?: return

        try {
            canvas.drawColor(Color.BLACK)
            val cw = canvas.width.toFloat()
            val ch = canvas.height.toFloat()
            val rotated = (rotationDeg % 180) != 0
            val bw = (if (rotated) bitmap.height else bitmap.width).toFloat()
            val bh = (if (rotated) bitmap.width else bitmap.height).toFloat()
            if (bw <= 0f || bh <= 0f) return

            val baseScale = if (cropToFill) {
                maxOf(cw / bw, ch / bh)
            } else {
                minOf(cw / bw, ch / bh)
            }
            val finalScale = baseScale * zoomScale.coerceIn(1f, 4f)

            transformMatrix.reset()
            transformMatrix.postTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
            transformMatrix.postScale(
                if (flipH) -1f else 1f,
                if (flipV) -1f else 1f
            )
            transformMatrix.postRotate(rotationDeg.toFloat())
            transformMatrix.postScale(finalScale, finalScale)
            transformMatrix.postTranslate(cw / 2f, ch / 2f)

            canvas.drawBitmap(bitmap, transformMatrix, drawPaint)
        } catch (_: Exception) {
        } finally {
            try {
                holder.unlockCanvasAndPost(canvas)
            } catch (_: Exception) { }
        }
    }
}

@Composable
fun LowLatencyVideoSurface(
    flipHorizontal: Boolean,
    flipVertical: Boolean,
    rotationDegrees: Int,
    zoomScale: Float,
    cropToFill: Boolean,
    onAttachRenderer: ((Bitmap) -> Unit) -> Unit,
    onDetachRenderer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val surfaceHolderRef = remember { arrayOfNulls<StreamSurfaceView>(1) }

    DisposableEffect(Unit) {
        onAttachRenderer { bmp ->
            surfaceHolderRef[0]?.renderFrame(bmp)
        }
        onDispose {
            onDetachRenderer()
            surfaceHolderRef[0] = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            StreamSurfaceView(ctx).also { view ->
                surfaceHolderRef[0] = view
                view.flipH = flipHorizontal
                view.flipV = flipVertical
                view.rotationDeg = rotationDegrees
                view.zoomScale = zoomScale
                view.cropToFill = cropToFill
            }
        },
        update = { view ->
            view.flipH = flipHorizontal
            view.flipV = flipVertical
            view.rotationDeg = rotationDegrees
            view.zoomScale = zoomScale
            view.cropToFill = cropToFill
        }
    )
}
