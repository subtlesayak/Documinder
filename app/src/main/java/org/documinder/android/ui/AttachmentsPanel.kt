package org.documinder.android.ui

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.documinder.android.data.Attachment
import org.documinder.android.data.AttachmentStore
import org.documinder.android.data.PendingAttachment
import org.documinder.android.security.ShareProvider
import kotlin.math.roundToInt

@Composable
internal fun AttachmentsPanel(store: AttachmentStore, documentId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stream = remember(store, documentId) {
        store.observe(documentId).map { Result.success(it) }.catch { emit(Result.failure(it)) }
    }
    val result by stream.collectAsStateWithLifecycle(initialValue = null)
    var busy by remember(documentId) { mutableStateOf(false) }
    var status by remember(documentId) { mutableStateOf<String?>(null) }
    var viewing by remember(documentId) { mutableStateOf<Attachment?>(null) }
    var sharing by remember(documentId) { mutableStateOf<Attachment?>(null) }
    var removing by remember(documentId) { mutableStateOf<Attachment?>(null) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            busy = true
            status = null
            scope.launch {
                try { store.attach(documentId, PendingAttachment.Imported(uri)) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { status = "Couldn’t attach this file. The size limit is 8 MiB per file." }
                finally { busy = false }
            }
        }
    }
    Text("Attachments", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    when {
        result == null -> CircularProgressIndicator()
        result?.isFailure == true -> Text("Couldn’t open attachments.")
        result?.getOrNull().isNullOrEmpty() -> Text("No attachments.")
        else -> result?.getOrNull().orEmpty().forEach { attachment ->
            Column {
                Text(attachment.name, style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (attachment.mime.startsWith("image/") || attachment.mime == "application/pdf")
                        TextButton(onClick = { viewing = attachment }) { Text("Preview") }
                    TextButton(onClick = { sharing = attachment }) { Text("Share") }
                    TextButton(onClick = { removing = attachment }) { Text("Remove") }
                }
            }
        }
    }
    OutlinedButton(enabled = !busy, onClick = { import.launch(arrayOf("image/*", "application/pdf")) }) {
        Text(if (busy) "Attaching…" else "Attach file")
    }
    OperationStatus(status, error = true)

    viewing?.let { PreviewAttachment(store, it) { viewing = null } }
    sharing?.let { attachment ->
        AlertDialog(onDismissRequest = { sharing = null },
            title = { Text("Share attachment?") },
            text = { Text("The app you choose can read or save a copy of this file.") },
            confirmButton = {
                TextButton(onClick = {
                    sharing = null
                    val uri = ShareProvider.uri(context, attachment.id)
                    val send = Intent(Intent.ACTION_SEND).setType(attachment.mime)
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .apply { clipData = ClipData.newRawUri("Document attachment", uri) }
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    try { context.startActivity(Intent.createChooser(send, "Share attachment")) }
                    catch (_: android.content.ActivityNotFoundException) { status = "No sharing app is available." }
                }) { Text("Choose app") }
            },
            dismissButton = { TextButton(onClick = { sharing = null }) { Text("Cancel") } })
    }
    removing?.let { attachment ->
        AlertDialog(onDismissRequest = { removing = null },
            title = { Text("Remove attachment?") },
            text = { Text(attachment.name) },
            confirmButton = { TextButton(onClick = {
                removing = null
                scope.launch {
                    try { store.delete(attachment.id) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { status = "Couldn’t remove the attachment." }
                }
            }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } })
    }
}

private data class RenderedAttachment(val bitmap: Bitmap, val pages: Int)

@Composable
private fun PreviewAttachment(store: AttachmentStore, attachment: Attachment, close: () -> Unit) {
    var page by remember(attachment.id) { mutableStateOf(0) }
    val preview by produceState<Result<RenderedAttachment>?>(null, attachment.id, page) {
        value = null
        value = try { Result.success(render(store, attachment, page)) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { Result.failure(error) }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(attachment.name, Modifier.align(Alignment.CenterVertically).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = close) { Text("Close") }
                }
                val rendered = preview?.getOrNull()
                when {
                    rendered != null -> ZoomablePage(
                        rendered, page, Modifier.weight(1f),
                        previous = { page-- }, next = { page++ }
                    )
                    else -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        if (preview == null) CircularProgressIndicator()
                        else OperationStatus("Couldn’t preview the attachment.", error = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomablePage(
    rendered: RenderedAttachment,
    page: Int,
    modifier: Modifier,
    previous: () -> Unit,
    next: () -> Unit
) {
    val bitmap = rendered.bitmap
    var size by remember(bitmap) { mutableStateOf(IntSize.Zero) }
    var zoom by remember(bitmap) { mutableStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }

    fun clamp(pan: Offset): Offset {
        val fit = minOf(size.width.toFloat() / bitmap.width, size.height.toFloat() / bitmap.height)
        val x = ((bitmap.width * fit * zoom - size.width) / 2f).coerceAtLeast(0f)
        val y = ((bitmap.height * fit * zoom - size.height) / 2f).coerceAtLeast(0f)
        return Offset(pan.x.coerceIn(-x, x), pan.y.coerceIn(-y, y))
    }

    fun scale(nextZoom: Float, pan: Offset = Offset.Zero) {
        val previousZoom = zoom
        zoom = nextZoom.coerceIn(1f, 4f)
        offset = clamp(offset * (zoom / previousZoom) + pan)
    }

    val transform = rememberTransformableState { magnification, pan, _ -> scale(zoom * magnification, pan) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged {
                size = it
                offset = clamp(offset)
            }.transformable(transform),
            contentAlignment = Alignment.Center
        ) {
            Image(bitmap.asImageBitmap(), "Attachment preview", Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = offset.x
                translationY = offset.y
            })
        }
        if (rendered.pages > 1) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = page > 0, onClick = previous) { Text("Previous page") }
                Text("Page ${page + 1} of ${rendered.pages}", Modifier.align(Alignment.CenterVertically).semantics {
                    liveRegion = LiveRegionMode.Polite
                })
                TextButton(enabled = page < rendered.pages - 1, onClick = next) { Text("Next page") }
            }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(enabled = zoom > 1f, onClick = { scale(zoom / 1.5f) }) { Text("Zoom out") }
            TextButton(enabled = zoom < 4f, onClick = { scale(zoom * 1.5f) }) { Text("Zoom in") }
            TextButton(enabled = zoom > 1f, onClick = { scale(1f) }) { Text("Fit page") }
            Text("${(zoom * 100).roundToInt()}%", Modifier.align(Alignment.CenterVertically).padding(start = 6.dp))
        }
    }
}

private suspend fun render(store: AttachmentStore, ref: Attachment, page: Int): RenderedAttachment = withContext(Dispatchers.IO) {
    if (ref.mime == "application/pdf") {
        val descriptor = store.open(ref.id)
        val renderer = try { PdfRenderer(descriptor) } catch (error: Exception) { descriptor.close(); throw error }
        renderer.use { pdf ->
            pdf.openPage(page).use {
                val scale = minOf(3f, 2000f / maxOf(it.width, it.height))
                val bitmap = Bitmap.createBitmap((it.width * scale).roundToInt().coerceAtLeast(1),
                    (it.height * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                RenderedAttachment(bitmap, pdf.pageCount)
            }
        }
    } else {
        val bytes = store.read(ref.id)
        try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            require(opts.outWidth > 0 && opts.outHeight > 0)
            opts.inSampleSize = 1
            while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 1600) opts.inSampleSize *= 2
            opts.inJustDecodeBounds = false
            RenderedAttachment(requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)), 1)
        } finally {
            bytes.fill(0)
        }
    }
}
