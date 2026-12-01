package org.documinder.android.recognition

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

@Suppress("UNUSED_PARAMETER")
internal fun createOcrEngine(context: Context): OcrEngine = MlKitEngine()

private class MlKitEngine : OcrEngine {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override suspend fun recognize(bitmap: Bitmap): List<TextLine> = suspendCoroutine { continuation ->
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { text ->
                continuation.resume(text.textBlocks.flatMap { block ->
                    block.lines.map { line ->
                        val bounds = line.boundingBox?.let { TextBox(it.left, it.top, it.right, it.bottom) }
                        TextLine(line.text, bounds, line.confidence)
                    }
                })
            }
            .addOnFailureListener(continuation::resumeWithException)
            .addOnCanceledListener { continuation.resumeWithException(kotlinx.coroutines.CancellationException()) }
    }

    override fun close() = recognizer.close()
}
