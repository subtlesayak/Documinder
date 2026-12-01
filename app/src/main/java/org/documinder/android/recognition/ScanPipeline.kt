package org.documinder.android.recognition

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.graphics.pdf.content.PdfPageTextContent
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.time.LocalDate
import org.documinder.android.data.AttachmentStore
import org.documinder.android.security.MemoryDescriptor
import kotlin.math.max
import kotlin.math.roundToInt

internal class ScanPipeline(private val context: Context, customTemplates: List<DocumentTemplate> = emptyList()) {
    private val catalog = TemplateCatalog(context)
    private val extractor = catalog.extractor(customTemplates)

    suspend fun image(bitmap: Bitmap): DocumentRecognition = withContext(Dispatchers.Default) {
        createOcrEngine(context).use { engine ->
            extractor.extract(recognizeOriented(engine, bitmap), LocalDate.now())
        }
    }

    suspend fun pdf(uri: Uri): DocumentRecognition = withContext(Dispatchers.IO) {
        val today = LocalDate.now()
        val earlierText = if (Build.VERSION.SDK_INT in Build.VERSION_CODES.S..Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13
        ) {
            runCatching { readBackportedTextLayers(uri) }.getOrDefault(emptyList())
        } else emptyList()
        val descriptor = openPdf(uri)
        val renderer = try {
            PdfRenderer(descriptor)
        } catch (failure: Exception) {
            descriptor.close()
            throw failure
        }
        renderer.use { pdf ->
            require(pdf.pageCount in 1..30) { "PDF page limit exceeded" }
            var engine: OcrEngine? = null
            try {
                val lines = buildList {
                    repeat(pdf.pageCount) { index ->
                        ensureActive()
                        pdf.openPage(index).use { page ->
                            val layer = if (Build.VERSION.SDK_INT >= 35) readTextLayer(page)
                                else earlierText.getOrNull(index).orEmpty()
                            val textResult = extractor.extract(layer, today)
                            val textHasValidity = textResult.expiryOptions.isNotEmpty() || textResult.explicitNoExpiry
                            val recognized = if (textHasValidity) layer else {
                                val ocr = engine ?: createOcrEngine(context).also { engine = it }
                                val scale = 2200f / max(page.width, page.height)
                                val bitmap = Bitmap.createBitmap(
                                    (page.width * scale).roundToInt().coerceAtLeast(1),
                                    (page.height * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888
                                )
                                try {
                                    bitmap.eraseColor(Color.WHITE)
                                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    layer + recognizeOriented(ocr, bitmap)
                                } finally {
                                    bitmap.recycle()
                                }
                            }
                            addAll(recognized.map { it.copy(page = index) })
                        }
                    }
                }
                extractor.extract(lines, today)
            } finally {
                engine?.close()
            }
        }
    }

    private fun openPdf(uri: Uri): ParcelFileDescriptor {
        val resolver = context.contentResolver
        val fd = requireNotNull(resolver.openFileDescriptor(uri, "r"))
        try {
            Os.lseek(fd.fileDescriptor, 0L, OsConstants.SEEK_SET)
            return fd
        } catch (failure: ErrnoException) {
            fd.close()
            if (failure.errno != OsConstants.ESPIPE) throw failure
            val data = requireNotNull(resolver.openInputStream(uri)).use {
                AttachmentStore.readBounded(it, 16 * 1024 * 1024)
            }
            return MemoryDescriptor(context).open(data)
        }
    }

    @RequiresApi(35)
    private fun readTextLayer(page: PdfRenderer.Page): List<TextLine> =
        runCatching { toTextLines(page.textContents) }.getOrDefault(emptyList())

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private fun readBackportedTextLayers(uri: Uri): List<List<TextLine>> {
        val descriptor = openPdf(uri)
        val renderer = try {
            PdfRendererPreV(descriptor)
        } catch (failure: Exception) {
            descriptor.close()
            throw failure
        }
        return renderer.use {
            require(it.pageCount in 1..30)
            (0 until it.pageCount).map { index ->
                it.openPage(index).use { page -> toTextLines(page.textContents) }
            }
        }
    }

    // Both guarded callers provide PdfPageTextContent, through API 35 or SDK Extension 13.
    @SuppressLint("NewApi")
    private fun toTextLines(parts: List<PdfPageTextContent>): List<TextLine> =
        parts.flatMap { part ->
            val bounds = part.bounds.firstOrNull()?.let {
                TextBox(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
            }
            part.text.lineSequence().filter(String::isNotBlank).map { TextLine(it, bounds, fromPdfTextLayer = true) }.toList()
        }

    suspend fun importedImage(uri: Uri): Bitmap = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longEdge = max(info.size.width, info.size.height)
                if (longEdge > 2400) {
                    val scale = 2400f / longEdge
                    decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1),
                        (info.size.height * scale).roundToInt().coerceAtLeast(1))
                }
            }
        } else {
            val resolver = context.contentResolver
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            require(options.outWidth > 0 && options.outHeight > 0)
            options.inSampleSize = 1
            while (max(options.outWidth, options.outHeight) / options.inSampleSize > 2400) options.inSampleSize *= 2
            options.inJustDecodeBounds = false
            val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: error("Image could not be decoded")
            val exif = resolver.openInputStream(uri)?.use { input ->
                runCatching { ExifInterface(input) }.getOrNull()
            }
            val matrix = Matrix().apply {
                if (exif?.isFlipped == true) postScale(-1f, 1f)
                postRotate(exif?.rotationDegrees?.toFloat() ?: 0f)
            }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                .also { if (it !== bitmap) bitmap.recycle() }
        }
    }

    private suspend fun recognizeOriented(engine: OcrEngine, source: Bitmap): List<TextLine> {
        val neutral = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(neutral)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(source, 0f, 0f, Paint().apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            })
            val first = engine.recognize(neutral)
            if (first.any { DateReader.find(it.text, DateFormat.entries.toSet()).isNotEmpty() }) return first
            var best = first
            var bestScore = orientationScore(best)
            for (angle in listOf(90, 180, 270)) {
                val rotated = rotate(neutral, angle)
                val lines = try { engine.recognize(rotated) } finally { rotated.recycle() }
                val score = orientationScore(lines)
                if (score > bestScore) {
                    best = lines
                    bestScore = score
                }
            }
            return best
        } finally {
            neutral.recycle()
        }
    }

    private fun orientationScore(lines: List<TextLine>): Int = lines.sumOf { line ->
        val dates = DateReader.find(line.text, DateFormat.entries.toSet()).size
        val confidence = line.confidence ?: 0.5f
        (line.text.count(Char::isLetterOrDigit) * confidence * confidence).toInt() + 50 * dates
    }

    companion object {
        fun rotate(bitmap: Bitmap, degrees: Int): Bitmap = Bitmap.createBitmap(
            bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees.toFloat()) }, true
        )
    }
}
