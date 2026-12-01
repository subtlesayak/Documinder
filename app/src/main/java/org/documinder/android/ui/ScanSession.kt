package org.documinder.android.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.documinder.android.data.PendingAttachment
import org.documinder.android.recognition.DocumentRecognition
import org.documinder.android.recognition.ScanDatePreviews
import org.documinder.android.recognition.ScanPipeline

// Keep scan data in memory while authentication or a system picker covers the activity.
internal class ScanSession : ViewModel() {
    var draft by mutableStateOf<ScanDraft?>(null)
        private set
    private var pickerOwner: ScanDraft? = null
    private var permissionOwner: ScanDraft? = null
    private var readJob: Job? = null

    fun open(entry: ScanEntry) {
        close()
        draft = ScanDraft(entry)
    }

    fun close() {
        readJob?.cancel()
        draft = null
    }

    fun chooseFile(launch: () -> Unit) {
        val current = draft ?: return
        if (pickerOwner == null) {
            pickerOwner = current
            launch()
        }
    }

    fun filePicked(uri: Uri?) {
        val owner = pickerOwner
        pickerOwner = null
        if (owner == null || owner !== draft) return
        owner.pickedFile = uri
        owner.cancelledImport = uri == null && owner.entry == ScanEntry.IMPORT &&
            owner.image == null && owner.failure == null && !owner.camera
    }

    fun requestCamera(launch: () -> Unit) {
        val current = draft ?: return
        if (permissionOwner == null) {
            permissionOwner = current
            launch()
        }
    }

    fun cameraPermission(granted: Boolean) {
        val owner = permissionOwner
        permissionOwner = null
        if (owner == null || owner !== draft) return
        owner.camera = granted
        if (!granted) owner.failure = "Camera permission is off. You can still import a file."
    }

    fun readFile(context: Context, pipeline: ScanPipeline, current: ScanDraft, uri: Uri) {
        read(current) {
            current.camera = false
            val isPdf = context.contentResolver.getType(uri) == "application/pdf" ||
                uri.lastPathSegment?.endsWith(".pdf", ignoreCase = true) == true
            if (isPdf) {
                val result = pipeline.pdf(uri)
                current.previews = pipeline.pdfPreviews(uri)
                current.result = result
            } else current.prepareCrop(pipeline.importedImage(uri))
            current.source = PendingAttachment.Imported(uri)
        }
    }

    fun readImage(pipeline: ScanPipeline, current: ScanDraft, original: Bitmap, corrected: Bitmap) {
        read(current) {
            try {
                val result = pipeline.image(corrected)
                current.previews = pipeline.imagePreviews(corrected)
                if (current.source is PendingAttachment.Photo) current.source = PendingAttachment.Photo(corrected)
                current.image = null
                current.result = result
            } finally {
                if (corrected !== original && (current.result == null)) {
                    corrected.recycle()
                }
            }
        }
    }

    private fun read(current: ScanDraft, process: suspend () -> Unit) {
        if (draft !== current || current.busy) return
        current.busy = true
        current.failure = null
        readJob = viewModelScope.launch {
            try {
                process()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.failure = "Couldn’t read this document. Try a clear image or a locally stored PDF."
            } finally {
                current.busy = false
            }
        }
    }
}

internal class ScanDraft(val entry: ScanEntry) {
    var opened = false
    var cancelledImport by mutableStateOf(false)
    var pickedFile by mutableStateOf<Uri?>(null)
    var camera by mutableStateOf(false)
    var image by mutableStateOf<Bitmap?>(null)
    var result by mutableStateOf<DocumentRecognition?>(null)
    var previews by mutableStateOf<ScanDatePreviews?>(null)
    var source by mutableStateOf<PendingAttachment?>(null)
    var busy by mutableStateOf(false)
    var failure by mutableStateOf<String?>(null)
    var selected by mutableStateOf<LocalDate?>(null)
    var keep by mutableStateOf(false)
    var confirmedFields by mutableStateOf<Map<String, String>>(emptyMap())
    var cropAngle by mutableStateOf(0)
    var cropPoints by mutableStateOf(defaultCropPoints)

    fun prepareCrop(bitmap: Bitmap) {
        cropAngle = 0
        cropPoints = defaultCropPoints
        image = bitmap
    }
}

internal val defaultCropPoints = listOf(Offset(0f, 0f), Offset(1f, 0f), Offset(1f, 1f), Offset(0f, 1f))
