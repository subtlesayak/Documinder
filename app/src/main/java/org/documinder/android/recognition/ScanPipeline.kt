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
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.graphics.pdf.content.PdfPageTextContent
import android.graphics.pdf.models.PageMatchBounds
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
import kotlin.math.abs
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
        openRenderer(uri).use { pdf ->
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

    fun pdfPreviews(uri: Uri) = ScanDatePreviews { candidate ->
        withContext(Dispatchers.IO) {
            openRenderer(uri).use { pdf ->
                pdf.openPage(candidate.page).use { page ->
                    val exact = if (candidate.fromPdfTextLayer) {
                        runCatching {
                            when {
                                Build.VERSION.SDK_INT >= 35 -> findDateRegion(page, candidate)
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                    SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13 ->
                                    findBackportedDateRegion(uri, candidate)
                                else -> null
                            }
                        }.getOrNull()
                    } else null
                    val region = exact ?: candidate.region ?: return@withContext null
                    renderDateCrop(page.width, page.height, region) { output, transform ->
                        page.render(output, null, transform, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }
    }

    fun imagePreviews(image: Bitmap) = ScanDatePreviews { candidate ->
        candidate.region?.let { region ->
            withContext(Dispatchers.Default) {
                renderDateCrop(image.width, image.height, region) { output, transform ->
                    Canvas(output).drawBitmap(image, transform, Paint(Paint.FILTER_BITMAP_FLAG))
                }
            }
        }
    }

    @RequiresApi(35)
    private fun findDateRegion(page: PdfRenderer.Page, candidate: DateCandidate): ScanRegion? =
        chooseDateRegion(page.searchText(candidate.printedValue), page.width, page.height, candidate.region)

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private fun findBackportedDateRegion(uri: Uri, candidate: DateCandidate): ScanRegion? =
        openBackportedRenderer(uri).use { pdf ->
            pdf.openPage(candidate.page).use { page ->
                chooseDateRegion(page.searchText(candidate.printedValue), page.width, page.height, candidate.region)
            }
        }

    // Both callers have guarded support for PageMatchBounds.
    @SuppressLint("NewApi")
    private fun chooseDateRegion(
        matches: List<PageMatchBounds>, width: Int, height: Int, hint: ScanRegion?
    ): ScanRegion? {
        val regions = matches.mapNotNull { match ->
            val bounds = RectF()
            match.bounds.forEach { bounds.union(it) }
            scanRegion(bounds, width, height, 0)
        }.distinct()
        if (hint == null) return regions.singleOrNull()
        return regions.firstOrNull {
            it.left < hint.right && it.right > hint.left && it.top < hint.bottom && it.bottom > hint.top
        }
    }

    private fun openRenderer(uri: Uri): PdfRenderer {
        val descriptor = openPdf(uri)
        return try {
            PdfRenderer(descriptor)
        } catch (failure: Exception) {
            descriptor.close()
            throw failure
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
        runCatching { toTextLines(page.textContents, page.width, page.height, page::searchText) }.getOrDefault(emptyList())

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private fun readBackportedTextLayers(uri: Uri): List<List<TextLine>> = openBackportedRenderer(uri).use {
        require(it.pageCount in 1..30)
        (0 until it.pageCount).map { index ->
            it.openPage(index).use { page -> toTextLines(page.textContents, page.width, page.height, page::searchText) }
        }
    }

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private fun openBackportedRenderer(uri: Uri): PdfRendererPreV {
        val descriptor = openPdf(uri)
        return try {
            PdfRendererPreV(descriptor)
        } catch (failure: Exception) {
            descriptor.close()
            throw failure
        }
    }

    // Both guarded callers provide PdfPageTextContent, through API 35 or SDK Extension 13.
    @SuppressLint("NewApi")
    private fun toTextLines(
        parts: List<PdfPageTextContent>, width: Int, height: Int, search: (String) -> List<PageMatchBounds>
    ): List<TextLine> {
        val offsets = mutableListOf<Int>()
        var partStart = 0
        val lines = parts.flatMap { part ->
            val text = Regex("[^\\r\\n]+").findAll(part.text).filter { it.value.isNotBlank() }.toList()
            val bounds = part.bounds
            val partLines = text.mapIndexed { index, value ->
                offsets += partStart + value.range.first
                val lineBounds = bounds.getOrNull(index).takeIf { bounds.size == text.size }
                val box = lineBounds?.let { TextBox(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
                val region = lineBounds?.let { scanRegion(it, width, height, 0) }
                TextLine(value.value, box, fromPdfTextLayer = true, region = region)
            }
            partStart += part.text.length
            partLines
        }
        val matchesByText = mutableMapOf<String, List<PageMatchBounds>>()
        return extractor.locatePdfTableCells(lines) { index, range ->
            val value = lines[index].text.substring(range)
            val matches = matchesByText.getOrPut(value) { runCatching { search(value) }.getOrDefault(emptyList()) }
            val offset = offsets[index] + range.first
            val match = matches.singleOrNull() ?: matches.minByOrNull { abs(it.textStartIndex - offset) }
                ?.takeIf { abs(it.textStartIndex - offset) <= 2 }
            val bounds = match?.bounds?.singleOrNull()
            val region = bounds?.let { scanRegion(it, width, height, 0) }
            if (bounds == null || region == null) null else
                TextLine(value, TextBox(bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt()),
                    fromPdfTextLayer = true, region = region)
        }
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
            if (first.any { DateReader.find(it.text, DateFormat.entries.toSet()).isNotEmpty() }) {
                return withRegions(first, source, 0)
            }
            var best = first
            var bestAngle = 0
            var bestScore = orientationScore(best)
            for (angle in listOf(90, 180, 270)) {
                val rotated = rotate(neutral, angle)
                val lines = try { engine.recognize(rotated) } finally { rotated.recycle() }
                val score = orientationScore(lines)
                if (score > bestScore) {
                    best = lines
                    bestAngle = angle
                    bestScore = score
                }
            }
            return withRegions(best, source, bestAngle)
        } finally {
            neutral.recycle()
        }
    }

    private fun withRegions(lines: List<TextLine>, source: Bitmap, rotation: Int): List<TextLine> {
        val swapped = rotation == 90 || rotation == 270
        val width = if (swapped) source.height else source.width
        val height = if (swapped) source.width else source.height
        return lines.map { line ->
            val region = line.box?.let {
                scanRegion(RectF(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()),
                    width, height, rotation)
            }
            line.copy(region = region)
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
