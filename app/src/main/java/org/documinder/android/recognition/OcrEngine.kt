package org.documinder.android.recognition

import android.graphics.Bitmap

internal interface OcrEngine : AutoCloseable {
    suspend fun recognize(bitmap: Bitmap): List<TextLine>
}
