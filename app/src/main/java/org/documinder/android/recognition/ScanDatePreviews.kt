package org.documinder.android.recognition

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

internal class ScanDatePreviews(private val render: suspend (DateCandidate) -> Bitmap?) {
    private data class Key(val page: Int, val region: ScanRegion?, val text: String?)

    private val rendering = Mutex()
    private val cache = object : LruCache<Key, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: Key, value: Bitmap): Int = value.allocationByteCount
    }

    suspend fun load(candidate: DateCandidate): Bitmap? = rendering.withLock {
        val key = Key(candidate.page, candidate.region, candidate.printedValue.takeIf { candidate.fromPdfTextLayer })
        cache.get(key)?.let { return@withLock it }
        try {
            render(candidate)?.also { cache.put(key, it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}

internal fun scanRegion(bounds: RectF, width: Int, height: Int, rotation: Int): ScanRegion? {
    val left = (bounds.left / width).coerceIn(0f, 1f)
    val top = (bounds.top / height).coerceIn(0f, 1f)
    val right = (bounds.right / width).coerceIn(0f, 1f)
    val bottom = (bounds.bottom / height).coerceIn(0f, 1f)
    if (!(left < right && top < bottom)) return null
    return ScanRegion(left, top, right, bottom, rotation)
}

internal fun renderDateCrop(
    width: Int, height: Int, region: ScanRegion, draw: (Bitmap, Matrix) -> Unit
): Bitmap {
    val transform = Matrix().apply { setRotate(region.rotation.toFloat()) }
    val frame = RectF(0f, 0f, width.toFloat(), height.toFloat())
    transform.mapRect(frame)
    val crop = RectF(region.left * frame.width(), region.top * frame.height(),
        region.right * frame.width(), region.bottom * frame.height())
    val lineHeight = crop.height()
    crop.inset(-lineHeight * 0.8f, -lineHeight * 0.65f)
    crop.intersect(0f, 0f, frame.width(), frame.height())
    val scale = minOf(840f / crop.width(), 220f / crop.height(), 4f)
    transform.postTranslate(-frame.left - crop.left, -frame.top - crop.top)
    transform.postScale(scale, scale)
    val output = Bitmap.createBitmap(
        (crop.width() * scale).roundToInt().coerceAtLeast(1),
        (crop.height() * scale).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888
    )
    return try {
        output.eraseColor(Color.WHITE)
        draw(output, transform)
        output
    } catch (failure: Throwable) {
        output.recycle()
        throw failure
    }
}
