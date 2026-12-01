package org.documinder.android.recognition

import android.content.Context
import android.graphics.Bitmap
import android.util.AtomicFile
import com.googlecode.tesseract.android.TessBaseAPI
import com.googlecode.tesseract.android.TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
import java.io.File

internal fun createOcrEngine(context: Context): OcrEngine = TesseractEngine(context)

private class TesseractEngine(context: Context) : OcrEngine {
    private val api = TessBaseAPI()

    init {
        try {
            val directory = installBundledModel(context)
            check(api.init(directory.absolutePath, "eng", TessBaseAPI.OEM_LSTM_ONLY))
            api.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
        } catch (failure: Exception) {
            api.recycle()
            throw failure
        }
    }

    override suspend fun recognize(bitmap: Bitmap): List<TextLine> {
        api.setImage(bitmap)
        api.setVariable("debug_file", "/dev/null")
        if (api.getUTF8Text().isNullOrBlank()) return emptyList()
        val iterator = api.resultIterator ?: return emptyList()
        return try {
            iterator.begin()
            buildList {
                do {
                    val text = iterator.getUTF8Text(RIL_TEXTLINE)?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        val rect = iterator.getBoundingRect(RIL_TEXTLINE)
                        add(TextLine(text, rect?.let { TextBox(it.left, it.top, it.right, it.bottom) },
                            iterator.confidence(RIL_TEXTLINE) / 100f))
                    }
                } while (iterator.next(RIL_TEXTLINE))
            }
        } finally {
            iterator.delete()
        }
    }

    override fun close() = api.recycle()

    companion object {
        @Synchronized
        private fun installBundledModel(context: Context): File {
            val root = File(context.noBackupFilesDir, "ocr-english-4.1.0")
            val parent = File(root, "tessdata").apply { mkdirs() }
            val model = File(parent, "eng.traineddata")
            if (!model.isFile) {
                val atomic = AtomicFile(model)
                val output = atomic.startWrite()
                try {
                    context.assets.open("tessdata/eng.traineddata").use { it.copyTo(output) }
                    atomic.finishWrite(output)
                } catch (error: Exception) {
                    atomic.failWrite(output)
                    throw error
                }
            }
            return root
        }
    }
}
