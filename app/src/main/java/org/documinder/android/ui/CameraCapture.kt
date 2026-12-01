package org.documinder.android.ui

import android.graphics.Bitmap
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.TorchState
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import org.documinder.android.recognition.ScanPipeline

@Composable
internal fun CaptureCamera(modifier: Modifier, chooseFile: () -> Unit, onImage: (Bitmap) -> Unit, onFailure: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val main = remember(context) { ContextCompat.getMainExecutor(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val controller = remember(context) {
        LifecycleCameraController(context.applicationContext).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        }
    }
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    val active = remember { AtomicBoolean(false) }
    DisposableEffect(controller, lifecycle) {
        active.set(true)
        var torch: LiveData<Int>? = null
        val observer = Observer<Int> { torchOn = it == TorchState.ON }
        val future = controller.initializationFuture
        future.addListener({
            if (active.get()) {
                try {
                    future.get()
                    controller.bindToLifecycle(lifecycle)
                    val info = controller.cameraInfo
                    hasTorch = info?.hasFlashUnit() == true
                    if (hasTorch) {
                        torch = info?.torchState
                        torch?.observe(lifecycle, observer)
                    }
                    ready = true
                } catch (_: Exception) {
                    onFailure()
                }
            }
        }, main)
        onDispose {
            active.set(false)
            torch?.removeObserver(observer)
            controller.unbind()
            executor.shutdown()
        }
    }
    fun capture() {
        busy = true
        controller.takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val bitmap = try {
                    val original = image.toBitmap()
                    val oriented = ScanPipeline.rotate(original, image.imageInfo.rotationDegrees)
                    if (oriented !== original) original.recycle()
                    val edge = maxOf(oriented.width, oriented.height)
                    if (edge <= 2400) oriented else {
                        val scaled = Bitmap.createScaledBitmap(oriented, (oriented.width * 2400L / edge).toInt().coerceAtLeast(1),
                            (oriented.height * 2400L / edge).toInt().coerceAtLeast(1), true)
                        if (scaled !== oriented) oriented.recycle()
                        scaled
                    }
                } catch (_: Exception) {
                    null
                } finally {
                    image.close()
                }
                main.execute {
                    if (!active.get()) bitmap?.recycle()
                    else if (bitmap == null) onFailure() else onImage(bitmap)
                }
            }

            override fun onError(exception: ImageCaptureException) {
                main.execute { if (active.get()) onFailure() }
            }
        })
    }

    Column(modifier.fillMaxHeight().background(Color(0xFF141713))) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            AndroidView(factory = {
                PreviewView(it).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FIT_CENTER
                    this.controller = controller
                }
            }, modifier = Modifier.matchParentSize())
            if (ready) CameraGuide(Modifier.matchParentSize())
            else CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.semantics { contentDescription = "Starting camera" }
            )
        }
        Surface(color = Color(0xFF1D231D), contentColor = Color(0xFFF2F6EE)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    Button(enabled = ready && !busy, onClick = ::capture) {
                        Text(if (busy) "Capturing…" else "Capture photo")
                    }
                    TextButton(
                        enabled = !busy, onClick = chooseFile,
                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFD2EED6))
                    ) { Text("Choose file") }
                    if (hasTorch) TextButton(
                        enabled = ready && !busy, onClick = { controller.enableTorch(!torchOn) },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFD2EED6))
                    ) { Text(if (torchOn) "Turn off torch" else "Turn on torch") }
                }
            }
        }
    }
}

@Composable
private fun CameraGuide(modifier: Modifier) {
    Canvas(modifier) {
        val width = minOf(size.width * 0.82f, size.height * 0.75f)
        val height = minOf(size.height * 0.82f, width * 1.35f)
        val startX = (size.width - width) / 2f
        val startY = (size.height - height) / 2f
        val length = minOf(width, height) * 0.15f
        for (xSign in listOf(1, -1)) for (ySign in listOf(1, -1)) {
            val corner = Offset(if (xSign > 0) startX else startX + width, if (ySign > 0) startY else startY + height)
            val horizontal = corner + Offset(length * xSign, 0f)
            val vertical = corner + Offset(0f, length * ySign)
            drawLine(Color.Black.copy(alpha = .55f), corner, horizontal, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            drawLine(Color.Black.copy(alpha = .55f), corner, vertical, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            drawLine(Color.White, corner, horizontal, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            drawLine(Color.White, corner, vertical, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}
