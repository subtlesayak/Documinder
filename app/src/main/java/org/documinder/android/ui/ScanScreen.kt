package org.documinder.android.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas as BitmapCanvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.documinder.android.data.Document
import org.documinder.android.data.DateOrder
import org.documinder.android.data.PendingAttachment
import org.documinder.android.data.UserTemplate
import org.documinder.android.recognition.DateCandidate
import org.documinder.android.recognition.DateField
import org.documinder.android.recognition.DateFormat
import org.documinder.android.recognition.DocumentRecognition
import org.documinder.android.recognition.ScanDatePreviews
import org.documinder.android.recognition.ScanPipeline

@Composable
internal fun ScanScreen(
    modifier: Modifier,
    templates: List<UserTemplate>,
    entry: ScanEntry,
    onClose: () -> Unit,
    review: (Document, PendingAttachment?) -> Unit
) {
    val context = LocalContext.current
    val pipeline = remember(context, templates) {
        ScanPipeline(context.applicationContext, templates.map(UserTemplate::recognitionTemplate))
    }
    val scope = rememberCoroutineScope()
    var camera by remember { mutableStateOf(false) }
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<DocumentRecognition?>(null) }
    var previews by remember { mutableStateOf<ScanDatePreviews?>(null) }
    var source by remember { mutableStateOf<PendingAttachment?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }

    fun process(read: suspend () -> Unit) {
        if (busy) return
        busy = true
        failure = null
        scope.launch {
            try {
                read()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failure = "Couldn’t read this document. Try a clear image or a locally stored PDF."
            } finally {
                busy = false
            }
        }
    }

    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null && entry == ScanEntry.IMPORT && !camera && failure == null) onClose()
        if (uri != null) process {
            camera = false
            source = PendingAttachment.Imported(uri)
            if (context.contentResolver.getType(uri) == "application/pdf" ||
                uri.lastPathSegment?.endsWith(".pdf", ignoreCase = true) == true
            ) {
                result = pipeline.pdf(uri)
                previews = pipeline.pdfPreviews(uri)
            } else image = pipeline.importedImage(uri)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        camera = it
        if (!it) failure = "Camera permission is off. You can still import a file."
    }
    fun openCamera() {
        failure = null
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) camera = true
        else permission.launch(Manifest.permission.CAMERA)
    }
    fun chooseFile() = import.launch(arrayOf("image/*", "application/pdf"))

    LaunchedEffect(entry) {
        when (entry) {
            ScanEntry.CAMERA -> openCamera()
            ScanEntry.IMPORT -> chooseFile()
        }
    }
    val recognized = result
    if (recognized != null && !busy) {
        ReviewScan(modifier, recognized, source, previews, templates.find { it.id == recognized.template.id }, review)
        return
    }
    if (camera && !busy) {
        CaptureCamera(modifier, ::chooseFile, onImage = {
            image = it
            source = PendingAttachment.Photo(it)
            camera = false
        }, onFailure = {
            camera = false
            failure = "The camera couldn’t capture a photo. Try again or import a file."
        })
        return
    }
    Column(modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(failure.orEmpty(), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        if (busy) {
            CircularProgressIndicator(Modifier.semantics { contentDescription = "Reading document" })
            Text("Reading on this device…")
        } else {
            val bitmap = image
            when {
                bitmap != null -> CropImage(bitmap, {
                    onClose()
                }) { corrected ->
                    process {
                        try {
                            val recognizedImage = pipeline.image(corrected)
                            previews = pipeline.imagePreviews(corrected)
                            if (source is PendingAttachment.Photo) source = PendingAttachment.Photo(corrected)
                            image = null
                            result = recognizedImage
                        } finally {
                            if (result == null && corrected !== bitmap) corrected.recycle()
                        }
                    }
                }
                else -> {
                    if (failure != null) {
                        Button(onClick = ::chooseFile) { Text("Choose file") }
                        OutlinedButton(onClick = ::openCamera) { Text("Open camera") }
                    }
                }
            }
        }
    }
}

private val pageCorners = listOf(Offset(0f, 0f), Offset(1f, 0f), Offset(1f, 1f), Offset(0f, 1f))

@Composable
private fun CropImage(original: Bitmap, reset: () -> Unit, submit: (Bitmap) -> Unit) {
    val context = LocalContext.current
    var angle by remember(original) { mutableStateOf(0) }
    val preview = remember(original, angle) { ScanPipeline.rotate(original, angle) }
    var points by remember(preview) { mutableStateOf(pageCorners) }
    var failure by remember(preview) { mutableStateOf(false) }
    var adjustment by remember(preview) { mutableStateOf(false) }
    var selectedCorner by remember(preview) { mutableStateOf(0) }
    val tint = MaterialTheme.colorScheme.primary
    Text("Adjust the page", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    Text("Drag the four corners to the page edges, or continue with the full image.")
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val ratio = preview.width.toFloat() / preview.height
        val width = minOf(maxWidth, 380.dp * ratio)
        val height = width / ratio
        Box(Modifier.size(width, height)) {
            Image(preview.asImageBitmap(), "Document preview", Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
            Canvas(Modifier.matchParentSize().pointerInput(preview) {
                var selected = -1
                detectDragGestures(
                    onDragStart = { start ->
                        val normalized = Offset(start.x / size.width, start.y / size.height)
                        selected = points.indices.minByOrNull { (points[it] - normalized).getDistance() } ?: -1
                    },
                    onDragEnd = { selected = -1 }
                ) { change, _ ->
                    if (selected >= 0) {
                        change.consume()
                        val end = Offset((change.position.x / size.width).coerceIn(0f, 1f),
                            (change.position.y / size.height).coerceIn(0f, 1f))
                        points = points.toMutableList().apply { set(selected, end) }
                    }
                }
            }) {
                val pixels = points.map { Offset(it.x * size.width, it.y * size.height) }
                pixels.indices.forEach { i ->
                    drawLine(tint, pixels[i], pixels[(i + 1) % 4], 3.dp.toPx())
                    drawCircle(tint, 8.dp.toPx(), pixels[i])
                }
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { angle = (angle + 90) % 360 }) { Text("Rotate") }
        TextButton(onClick = { points = pageCorners; failure = false }) { Text("Reset crop") }
        TextButton(onClick = { adjustment = !adjustment }) { Text(if (adjustment) "Hide crop controls" else "Crop controls") }
    }
    if (adjustment) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Top left", "Top right", "Bottom right", "Bottom left").forEachIndexed { index, position ->
                FilterChip(index == selectedCorner, { selectedCorner = index }, { Text(position) })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Up" to Offset(0f, -.02f), "Down" to Offset(0f, .02f),
                "Left" to Offset(-.02f, 0f), "Right" to Offset(.02f, 0f)).forEach { (direction, delta) ->
                OutlinedButton(onClick = {
                    val next = points[selectedCorner] + delta
                    points = points.toMutableList().apply {
                        set(selectedCorner, Offset(next.x.coerceIn(0f, 1f), next.y.coerceIn(0f, 1f)))
                    }
                }) { Text("Move $direction") }
            }
        }
    }
    if (failure) Text("Move the corners into page order and try again.", color = MaterialTheme.colorScheme.error)
    Button(onClick = {
        val corrected = runCatching { correctPerspective(preview, points) }.getOrNull()
        if (corrected == null) failure = true
        else submit(if (corrected === preview && preview !== original) corrected.copy(Bitmap.Config.ARGB_8888, false) else corrected)
    }) { Text("Read document") }
    TextButton(onClick = reset) { Text("Choose another file") }
}

private fun correctPerspective(bitmap: Bitmap, points: List<Offset>): Bitmap {
    if (points == pageCorners) return bitmap
    val src = points.map { Offset(it.x * bitmap.width, it.y * bitmap.height) }
    for (i in src.indices) {
        val a = src[(i + 1) % 4] - src[i]
        val b = src[(i + 2) % 4] - src[(i + 1) % 4]
        require(a.x * b.y - a.y * b.x > 0)
    }
    val width = maxOf((src[1] - src[0]).getDistance(), (src[2] - src[3]).getDistance()).toInt()
    val height = maxOf((src[3] - src[0]).getDistance(), (src[2] - src[1]).getDistance()).toInt()
    require(width >= 32 && height >= 32)
    val transform = Matrix()
    require(transform.setPolyToPoly(src.flatMap { listOf(it.x, it.y) }.toFloatArray(), 0,
        floatArrayOf(0f, 0f, width.toFloat(), 0f, width.toFloat(), height.toFloat(), 0f, height.toFloat()), 0, 4))
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        BitmapCanvas(this).drawBitmap(bitmap, transform, Paint(Paint.FILTER_BITMAP_FLAG))
    }
}

@Composable
private fun ReviewScan(
    modifier: Modifier,
    result: DocumentRecognition,
    source: PendingAttachment?,
    previews: ScanDatePreviews?,
    customTemplate: UserTemplate?,
    review: (Document, PendingAttachment?) -> Unit
) {
    var selected by remember(result) { mutableStateOf<LocalDate?>(null) }
    var keep by remember(result) { mutableStateOf(false) }
    var openedCrop by remember(result) { mutableStateOf<Pair<DateCandidate, Bitmap>?>(null) }
    val showCrops = remember(result) {
        result.dateOrderWarning || result.candidates.any { it.ambiguousFormat != null } ||
            result.candidates.asSequence().map { it.date }.distinct().drop(2).any()
    }
    val datePreviews = previews.takeIf { showCrops }
    fun openCrop(candidate: DateCandidate, bitmap: Bitmap) {
        openedCrop = candidate to bitmap
    }
    var confirmedFields by remember(result) { mutableStateOf<Map<String, String>>(emptyMap()) }
    val preferredFormat = when (LocalDateOrder.current) {
        DateOrder.DAY_FIRST -> DateFormat.DMY
        DateOrder.MONTH_FIRST -> DateFormat.MDY
    }
    val (options, other) = remember(result, preferredFormat) {
        val byPreference = compareByDescending<DateCandidate> { it.score }
            .thenByDescending { it.ambiguousFormat == preferredFormat }
        result.expiryOptions.sortedWith(byPreference) to result.candidates
            .filterNot { it.field == DateField.EXPIRY }
            .distinctBy { it.field to it.date }
            .sortedWith(byPreference)
            .groupBy { it.field }
    }
    val labeled = other.filterKeys { it != DateField.UNKNOWN }
    val unlabeled = other[DateField.UNKNOWN].orEmpty()
    val document = remember(result) {
        Document(title = "", category = result.template.category, renewalInstructions = result.template.renewalInstructions.orEmpty(),
            renewalPortal = result.template.renewalPortal)
    }
    fun draft(): Document = document.copy(fields = customTemplate?.fields.orEmpty().associateWith { "" } + confirmedFields)
    fun continueManually() {
        review(draft().copy(needsVerification = !result.explicitNoExpiry || options.isNotEmpty()), source.takeIf { keep })
    }

    Column(modifier.fillMaxHeight()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val heading = when {
                        options.size > 1 -> "Choose the expiry date"
                        options.size == 1 -> "Confirm the expiry date"
                        result.explicitNoExpiry -> "No expiry stated"
                        result.candidates.isEmpty() -> "No dates found"
                        else -> "Review dates found"
                    }
                    Text(heading, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    if (options.isEmpty() && !result.explicitNoExpiry) {
                        Text(if (result.candidates.isEmpty()) "Check the original for dates and enter them manually."
                            else "If the document has an expiry date, you can enter it in the next step.")
                    }
                    if (options.any { it.ambiguousFormat != null }) {
                        Text("Check the month on your document.")
                    }
                    if (result.dateOrderWarning) {
                        Text("An expiry suggestion comes before the issue or effective date.",
                            color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            items(options) { candidate ->
                ReviewDateRadio(selected == candidate.date, { selected = candidate.date }) {
                    DateDetails(candidate, showField = false, datePreviews, ::openCrop)
                }
            }
            if (options.isNotEmpty()) {
                item { TextButton(onClick = ::continueManually) { Text("Enter details manually") } }
            }
            if (result.template.id != "custom") {
                item { Text("Suggested category · ${result.template.category}") }
            }
            if (labeled.isNotEmpty()) {
                item {
                    Text("Other dates", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                }
                item { Text("Select the dates you want to save with this document.") }
                labeled.forEach { (field, candidates) ->
                    val label = field.label
                    if (candidates.size == 1) {
                        item {
                            val candidate = candidates.single()
                            val value = candidate.date.toString()
                            val confirmed = confirmedFields[label] == value
                            Row(Modifier.fillMaxWidth().toggleable(confirmed, role = Role.Checkbox, onValueChange = {
                                confirmedFields = if (it) confirmedFields + (label to value) else confirmedFields - label
                            }).padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Checkbox(confirmed, onCheckedChange = null)
                                Box(Modifier.weight(1f)) {
                                    DateDetails(candidate, showField = true, datePreviews, ::openCrop)
                                }
                            }
                        }
                    } else {
                        item { Text(label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall) }
                        items(candidates) { candidate ->
                            val value = candidate.date.toString()
                            ReviewDateRadio(confirmedFields[label] == value, {
                                confirmedFields = confirmedFields + (label to value)
                            }) { DateDetails(candidate, showField = false, datePreviews, ::openCrop) }
                        }
                        item {
                            ReviewDateRadio(label !in confirmedFields, { confirmedFields = confirmedFields - label }) {
                                Text("Leave ${label.lowercase(Locale.ROOT)} blank")
                            }
                        }
                    }
                }
            }
            if (unlabeled.isNotEmpty()) {
                item {
                    Text("Unlabeled dates", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                }
                item { Text("Check the document before entering one of these dates.") }
                items(unlabeled) { DateDetails(it, showField = false, datePreviews, ::openCrop) }
            }
        }
        Surface(tonalElevation = 3.dp) {
            val label = when {
                options.isNotEmpty() -> "Use expiry date"
                result.explicitNoExpiry -> "Continue with no expiry"
                else -> "Enter details manually"
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                if (source != null) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(keep, role = Role.Checkbox, onValueChange = { keep = it }),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Checkbox(keep, onCheckedChange = null)
                        Text("Attach scanned copy")
                    }
                }
                Button(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    enabled = options.isEmpty() || selected != null,
                    onClick = {
                        if (options.isEmpty()) continueManually()
                        else review(draft().copy(expiry = selected, reminderOffsets = result.template.reminders), source.takeIf { keep })
                    }
                ) { Text(label) }
            }
        }
    }
    openedCrop?.let { (candidate, bitmap) ->
        AlertDialog(
            onDismissRequest = { openedCrop = null },
            title = { Text("Date on page ${candidate.page + 1}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(bitmap.asImageBitmap(), "Enlarged scanned date", Modifier.fillMaxWidth())
                    Text("Printed as ${candidate.printedValue}")
                }
            },
            confirmButton = { TextButton(onClick = { openedCrop = null }) { Text("Close") } }
        )
    }
}

@Composable
private fun ReviewDateRadio(selected: Boolean, onClick: () -> Unit, details: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(selected, onClick = null)
        Box(Modifier.weight(1f)) { details() }
    }
}

@Composable
private fun DateDetails(
    candidate: DateCandidate,
    showField: Boolean,
    previews: ScanDatePreviews?,
    openCrop: (DateCandidate, Bitmap) -> Unit
) {
    val date = candidate.date.format(dateReviewDisplay)
    val format = when (candidate.ambiguousFormat) {
        DateFormat.DMY -> "Day first (DD/MM/YYYY)"
        DateFormat.MDY -> "Month first (MM/DD/YYYY)"
        else -> null
    }
    val evidence = listOfNotNull(
        candidate.sourceLabel?.let { "“$it”" },
        candidate.printedValue.takeUnless { it == date }?.let { "Printed as $it" },
        "Page ${candidate.page + 1}"
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (showField) Text(candidate.field.label, style = MaterialTheme.typography.titleSmall)
            Text(date, style = MaterialTheme.typography.bodyLarge)
            if (format != null) Text(format, style = MaterialTheme.typography.bodyMedium)
            Text(evidence, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (previews != null && (candidate.region != null || candidate.fromPdfTextLayer)) {
            key(previews, candidate.page, candidate.region, candidate.printedValue) {
                val crop by produceState<Bitmap?>(null) { value = previews.load(candidate) }
                crop?.let { bitmap ->
                    val shape = MaterialTheme.shapes.small
                    Image(
                        bitmap.asImageBitmap(), "Scan crop for $date",
                        Modifier.size(width = 88.dp, height = 48.dp).clip(shape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                            .clickable(role = Role.Button, onClickLabel = "Enlarge scan crop") { openCrop(candidate, bitmap) }
                            .padding(3.dp),
                        contentScale = ContentScale.Fit
                    )
                }
            }
        }
    }
}
