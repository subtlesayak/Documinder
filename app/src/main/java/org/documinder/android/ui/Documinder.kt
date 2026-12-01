package org.documinder.android.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.room.withTransaction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.documinder.android.DocuminderApp
import org.documinder.android.data.DateOrder
import org.documinder.android.data.Document
import org.documinder.android.data.Validity
import org.documinder.android.reminders.ReminderPlan
import org.documinder.android.reminders.ReminderScheduler
import org.documinder.android.recognition.TemplateCatalog
import org.documinder.android.security.PrivacyOptions

private enum class Destination(val label: String, val compactLabel: String) {
    OVERVIEW("Overview", "Home"), DOCUMENTS("Documents", "Docs"), CALENDAR("Calendar", "Dates"),
    PROFILES("Profiles", "Lists"), SETTINGS("Settings", "Setup")
}
private enum class SettingsPage(val label: String) {
    DATE_ORDER("Date order"), APPEARANCE("Appearance"), REMINDERS("Reminder health"),
    PRIVACY("Privacy and backup"), TEMPLATES("Templates")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Documinder(
    app: DocuminderApp,
    privacy: PrivacyOptions,
    useDeviceColors: Boolean,
    editorSession: DocumentEditorSession,
    scanSession: ScanSession,
    backupSession: BackupSession,
    launchBackupPicker: (Boolean) -> Unit,
    launchScanFilePicker: () -> Unit,
    launchScanCameraPermission: () -> Unit,
    authenticate: (() -> Unit, () -> Unit) -> Unit,
    requestNotifications: () -> Unit,
    requestedRenewal: String?,
    consumeRenewal: () -> Unit
) = DocuminderTheme(useDeviceColors) {
    val records = remember(app) {
        app.documents.documents.map { Result.success(it) }.catch { emit(Result.failure(it)) }
    }
    val outcome by records.collectAsStateWithLifecycle(initialValue = null)
    val documents = outcome?.getOrNull()
    val profileFlow = remember(app) { app.collections.profiles.catch { emit(emptyList()) } }
    val templateFlow = remember(app) { app.collections.templates.catch { emit(emptyList()) } }
    val profiles by profileFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val templates by templateFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val dateOrderFlow = remember(app) { app.displayPreferences.order.catch { emit(DateOrder.default) } }
    val dateOrder by dateOrderFlow.collectAsStateWithLifecycle(initialValue = DateOrder.default)
    var destination by remember { mutableStateOf(Destination.OVERVIEW) }
    var lastPrimary by remember { mutableStateOf(Destination.OVERVIEW) }
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val editor = editorSession.draft
    var confirmDiscard by remember { mutableStateOf(false) }
    var addOptions by remember { mutableStateOf(false) }
    var pickingTemplate by remember { mutableStateOf(false) }
    val activeScan = scanSession.draft
    var documentQuery by remember { mutableStateOf("") }
    var documentCategory by remember { mutableStateOf<String?>(null) }
    var selectedProfileId by remember { mutableStateOf<String?>(null) }
    val destinationState = rememberSaveableStateHolder()
    var renewing by remember { mutableStateOf(false) }
    var detailId by remember { mutableStateOf<String?>(null) }
    val detail = documents?.find { it.id == detailId }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(lifecycle) { today = LocalDate.now() }
    LaunchedEffect(backupSession.target) {
        if (backupSession.target != null) {
            if (destination != Destination.SETTINGS) lastPrimary = destination
            destination = Destination.SETTINGS
            settingsPage = SettingsPage.PRIVACY
        }
    }
    LaunchedEffect(requestedRenewal, documents, editor, activeScan) {
        if (requestedRenewal != null && documents != null && editor == null && activeScan == null) {
            val record = documents.firstOrNull { it.id == requestedRenewal && !it.archived }
            if (record != null) {
                addOptions = false
                pickingTemplate = false
                confirmDiscard = false
                detailId = record.id
                renewing = true
            }
            consumeRenewal()
        }
    }

    LaunchedEffect(editorSession.saveResult) {
        val result = editorSession.saveResult ?: return@LaunchedEffect
        val id = result.getOrNull()
        if (id != null) {
            addOptions = false
            pickingTemplate = false
            confirmDiscard = false
            detailId = id
            renewing = false
        } else snackbar.showSnackbar("Couldn’t save the document.")
        editorSession.consumeSaveResult()
    }

    fun save(document: Document) {
        editorSession.save(document) { record, attachment ->
            app.database.withTransaction {
                app.documents.save(record)
                if (attachment != null) app.attachments.attach(record.id, attachment)
            }
            ReminderScheduler.reconcile(app)
        }
    }

    fun remove(document: Document) {
        scope.launch {
            if (runCatching { app.documents.delete(document.id) }.isSuccess) {
                ReminderScheduler.reconcile(app)
                detailId = null
            } else snackbar.showSnackbar("Couldn’t delete the document.")
        }
    }

    fun closeEditor() {
        editorSession.close()
        confirmDiscard = false
    }

    fun closeScan() {
        scanSession.close()
        addOptions = true
    }

    fun goBack() {
        if (editorSession.saving) return
        when {
            editor != null -> if (editor.dirty) confirmDiscard = true else closeEditor()
            activeScan != null -> closeScan()
            pickingTemplate -> pickingTemplate = false
            addOptions -> addOptions = false
            detailId != null -> detailId = null
            destination == Destination.SETTINGS && settingsPage != null -> settingsPage = null
            destination == Destination.SETTINGS -> destination = lastPrimary
            else -> destination = Destination.OVERVIEW
        }
    }

    val nested = editor != null || activeScan != null || detailId != null || addOptions
    val settingsDetail = destination == Destination.SETTINGS && settingsPage != null
    val configuration = LocalConfiguration.current
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp().value }
    val compactLabels = width < 375 || configuration.fontScale > 1.2f
    val shortLabels = configuration.fontScale > 1.35f &&
        width / configuration.fontScale < 270
    BackHandler(enabled = nested || destination != Destination.OVERVIEW) { goBack() }
    CompositionLocalProvider(LocalDateOrder provides dateOrder) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(when {
                        editor != null -> if (documents?.any { it.id == editor.original.id } == true) "Edit document" else "Add document"
                        activeScan != null -> "Scan document"
                        pickingTemplate -> "Document templates"
                        addOptions -> "Add document"
                        detailId != null -> "Document"
                        settingsDetail -> settingsPage?.label ?: Destination.SETTINGS.label
                        destination == Destination.OVERVIEW -> "Documinder"
                        else -> destination.label
                    }, Modifier.semantics { heading() }) },
                    navigationIcon = { if (nested || settingsDetail) TextButton(onClick = { goBack() }) { Text("Back") } }
                )
            },
            bottomBar = {
                if (!nested) NavigationBar {
                    Destination.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = destination == tab,
                            modifier = if (shortLabels || compactLabels && tab == Destination.DOCUMENTS)
                                Modifier.semantics { contentDescription = tab.label } else Modifier,
                            onClick = {
                                if (tab == Destination.SETTINGS && destination != Destination.SETTINGS) lastPrimary = destination
                                settingsPage = null
                                destination = tab
                            },
                            icon = { NavigationGlyph(tab) },
                            label = {
                                val compact = shortLabels || compactLabels && tab == Destination.DOCUMENTS
                                Text(if (compact) tab.compactLabel else tab.label,
                                    modifier = if (compact) Modifier.clearAndSetSemantics {} else Modifier,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        )
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
            containerColor = MaterialTheme.colorScheme.surface
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                val frame = Modifier.widthIn(max = 720.dp).fillMaxWidth()
                val editing = editor
                when {
                    documents == null && outcome == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    documents == null -> Text("The encrypted vault couldn’t be opened.", frame.padding(24.dp))
                    editing != null -> DocumentEditor(editing, frame, profiles, templates, documents, editorSession.saving, ::save)
                    activeScan != null -> ScanScreen(
                        frame, templates, scanSession, activeScan, launchScanFilePicker, launchScanCameraPermission, ::closeScan
                    ) { draft, attachment ->
                        closeScan()
                        editorSession.open(draft, attachment)
                    }
                    pickingTemplate -> {
                        val context = LocalContext.current
                        val builtIn = remember(context) { TemplateCatalog(context).templates }
                        TemplatePicker(frame, builtIn, templates) { draft ->
                            editorSession.open(draft)
                        }
                    }
                    addOptions -> AddDocumentScreen(frame, scanSession::open, { editorSession.open(Document(title = "")) }, { pickingTemplate = true })
                    detail != null -> {
                        DocumentDetail(detail, today, frame, profiles.find { it.id == detail.profileId },
                            { editorSession.open(detail) }, { renewing = true }, ::save, ::remove) {
                            AttachmentsPanel(app.attachments, detail.id)
                        }
                        if (renewing) RenewDialog(detail, today, { renewing = false }, ::save)
                    }
                    destination == Destination.SETTINGS -> when (settingsPage) {
                        SettingsPage.REMINDERS -> ReminderSettings(documents, frame, requestNotifications)
                        else -> Column(frame.verticalScroll(key(settingsPage) { rememberScrollState() }).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            when (settingsPage) {
                                SettingsPage.PRIVACY -> PrivacyPanel(app, privacy, backupSession, launchBackupPicker, authenticate)
                                SettingsPage.TEMPLATES -> TemplatesPanel(app, templates)
                                SettingsPage.APPEARANCE -> AppearanceSettings(useDeviceColors) { enabled ->
                                    scope.launch {
                                        try {
                                            app.displayPreferences.setDeviceColors(enabled)
                                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            snackbar.showSnackbar("Couldn’t save the appearance setting.")
                                        }
                                    }
                                }
                                SettingsPage.DATE_ORDER -> DateOrderSettings(dateOrder) { order ->
                                    scope.launch {
                                        try {
                                            app.displayPreferences.setOrder(order)
                                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            snackbar.showSnackbar("Couldn’t save the date order.")
                                        }
                                    }
                                }
                                else -> SettingsPage.entries.forEach { page ->
                                    OutlinedButton(onClick = { settingsPage = page }, modifier = Modifier.fillMaxWidth()) {
                                        Text(if (page == SettingsPage.DATE_ORDER) "${page.label} · ${dateOrder.label}" else page.label)
                                    }
                                }
                            }
                        }
                    }
                    destination == Destination.DOCUMENTS -> destinationState.SaveableStateProvider(destination.name) {
                        DocumentList(documents, profiles, today, frame, documentQuery, { documentQuery = it },
                            documentCategory, { documentCategory = it },
                            { addOptions = true }, { detailId = it.id })
                    }
                    destination == Destination.CALENDAR -> destinationState.SaveableStateProvider(destination.name) {
                        CalendarScreen(documents, today, frame) { detailId = it.id }
                    }
                    destination == Destination.PROFILES -> destinationState.SaveableStateProvider(destination.name) {
                        ProfilesScreen(app, profiles, documents, today, frame, selectedProfileId,
                            { selectedProfileId = it }, { detailId = it.id })
                    }
                    else -> Overview(documents, today, frame, { addOptions = true }, { detailId = it.id })
                }
            }
        }
        if (confirmDiscard) AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard your changes?") },
            text = { Text("Changes to this document will be lost.") },
            confirmButton = { TextButton(onClick = ::closeEditor) { Text("Discard changes") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } }
        )
    }
}

@Composable
private fun NavigationGlyph(destination: Destination) {
    val color = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(22.dp)) {
        val stroke = Stroke(1.7.dp.toPx())
        if (destination == Destination.DOCUMENTS) {
            drawRoundRect(color, Offset(size.width * .2f, size.height * .08f), Size(size.width * .6f, size.height * .84f), CornerRadius(2.dp.toPx()), style = stroke)
            repeat(2) { line ->
                val y = size.height * (.4f + line * .2f)
                drawLine(color, Offset(size.width * .34f, y), Offset(size.width * .66f, y), stroke.width)
            }
        } else if (destination == Destination.CALENDAR) {
            drawRoundRect(color, Offset(size.width * .1f, size.height * .17f), Size(size.width * .8f, size.height * .73f),
                CornerRadius(2.dp.toPx()), style = stroke)
            drawLine(color, Offset(size.width * .12f, size.height * .39f), Offset(size.width * .88f, size.height * .39f), stroke.width)
            repeat(2) { index ->
                val x = size.width * (.32f + index * .36f)
                drawLine(color, Offset(x, size.height * .06f), Offset(x, size.height * .29f), stroke.width)
            }
        } else if (destination == Destination.PROFILES) {
            drawCircle(color, size.width * .16f, Offset(size.width * .5f, size.height * .28f), style = stroke)
            drawRoundRect(color, Offset(size.width * .15f, size.height * .57f), Size(size.width * .7f, size.height * .29f),
                CornerRadius(3.dp.toPx()), style = stroke)
        } else if (destination == Destination.SETTINGS) {
            val radius = size.minDimension / 2f
            drawCircle(color, radius * .63f, center, style = stroke)
            drawCircle(color, radius * .25f, center, style = stroke)
            repeat(8) { index ->
                val angle = index * PI / 4.0
                val unit = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                drawLine(color, center + unit * (radius * .62f), center + unit * (radius * .88f),
                    strokeWidth = stroke.width)
            }
        } else {
            val cell = size.width * .34f
            repeat(4) { i ->
                drawRoundRect(color, Offset(size.width * .1f + (i % 2) * size.width * .46f, size.height * .1f + (i / 2) * size.height * .46f), Size(cell, cell), CornerRadius(2.dp.toPx()), style = stroke)
            }
        }
    }
}

@Composable
private fun Overview(documents: List<Document>, today: LocalDate, modifier: Modifier, add: () -> Unit, open: (Document) -> Unit) {
    val active = documents.filterNot { it.archived }
    val attention = active.filter { it.validity(today) in setOf(Validity.UNVERIFIED, Validity.EXPIRED, Validity.SOON) }
        .sortedWith(compareBy<Document> { !it.needsVerification }.thenBy { it.expiry })
    val upcoming = active.filter { it.expiry != null && it.validity(today) == Validity.VALID }.sortedBy { it.expiry }
    val counts = active.groupingBy { it.validity(today) }.eachCount()
    val configuration = LocalConfiguration.current
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp().value }
    val columns = if (width >= 360 && configuration.fontScale <= 1.25f) 3 else 2
    val renewals = active.mapNotNull { document ->
        val value = document.fields[org.documinder.android.recognition.DateField.RENEWAL.label] ?: return@mapNotNull null
        val date = runCatching { LocalDate.parse(value) }.getOrNull() ?: return@mapNotNull null
        (document to date).takeIf { !document.needsVerification && date >= today }
    }.sortedBy { it.second }
    LazyColumn(modifier, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Document status", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Validity.VALID, Validity.SOON, Validity.EXPIRED).chunked(columns).forEach { group ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        group.forEach { status -> ValiditySummary(status, counts[status] ?: 0, Modifier.weight(1f)) }
                    }
                }
                counts[Validity.NO_EXPIRY]?.let { Text("$it without an expiry date", style = MaterialTheme.typography.bodyMedium) }
            }
        }
        item {
            Button(onClick = add) { Text("Add document") }
        }
        item { Text("Needs attention", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
        if (attention.isEmpty()) item {
            Text(if (active.isEmpty()) "Add a document to track its next deadline." else "No documents need attention.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(attention, key = { it.id }) { DocumentCard(it, today) { open(it) } }
        if (renewals.isNotEmpty()) {
            item { Text("Upcoming renewals", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
            items(renewals, key = { "renewal:" + it.first.id }) { (document, date) ->
                Card(onClick = { open(document) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(document.title, style = MaterialTheme.typography.titleMedium)
                        Text(date.format(dateDisplay), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        item { Text("Upcoming expirations", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
        if (upcoming.isEmpty()) item { Text("No upcoming expirations.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(upcoming, key = { it.id }) { DocumentCard(it, today) { open(it) } }
    }
}

@Composable
private fun ValiditySummary(validity: Validity, count: Int, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, color = when (validity) {
        Validity.EXPIRED -> colors.errorContainer
        Validity.SOON -> colors.tertiaryContainer
        else -> colors.secondaryContainer
    }, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(validity.label, style = MaterialTheme.typography.labelLarge)
            Text(count.toString(), style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun DocumentList(
    documents: List<Document>,
    profiles: List<org.documinder.android.data.Profile>,
    today: LocalDate,
    modifier: Modifier,
    query: String,
    setQuery: (String) -> Unit,
    category: String?,
    setCategory: (String?) -> Unit,
    add: () -> Unit,
    open: (Document) -> Unit
) {
    var archived by rememberSaveable { mutableStateOf(false) }
    var byExpiry by rememberSaveable { mutableStateOf(true) }
    var statusFilter by rememberSaveable { mutableStateOf<Validity?>(null) }
    val categories = documents.filter { it.archived == archived }.map { it.category }.distinct().sorted()
    val matches = documents.filter {
        it.archived == archived && (category == null || it.category == category) &&
            (statusFilter == null || it.validity(today) == statusFilter) &&
            (it.title.contains(query, ignoreCase = true) || it.category.contains(query, ignoreCase = true) ||
                it.tags.any { tag -> tag.contains(query, true) } ||
                profiles.any { profile -> profile.id == it.profileId && profile.name.contains(query, true) })
    }.let { results ->
        if (byExpiry) results.sortedWith(compareBy<Document> { it.expiry == null }.thenBy { it.expiry })
        else results.sortedByDescending { it.editedAt }
    }
    LazyColumn(modifier, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(query, setQuery, Modifier.fillMaxWidth(), label = { Text("Search documents") }, singleLine = true)
                if (categories.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(category == null, { setCategory(null) }, { Text("All categories") })
                    categories.forEach { value -> FilterChip(category == value, { setCategory(value) }, { Text(value) }) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!archived, { archived = false; setCategory(null) }, { Text("Active") })
                    FilterChip(archived, { archived = true; setCategory(null) }, { Text("Archived") })
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Validity.SOON, Validity.EXPIRED, Validity.UNVERIFIED).forEach { status ->
                        FilterChip(statusFilter == status, { statusFilter = if (statusFilter == status) null else status },
                            { Text(status.label) })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = add) { Text("Add document") }
                    OutlinedButton(onClick = { byExpiry = !byExpiry }) {
                        Text(if (byExpiry) "Sort by recently edited" else "Sort by expiry")
                    }
                }
            }
        }
        if (matches.isEmpty()) item {
            if (query.isNotBlank() || category != null || statusFilter != null) {
                Text("No documents match these filters.")
                TextButton(onClick = { setQuery(""); setCategory(null); statusFilter = null }) { Text("Clear filters") }
            } else Text(if (archived) "No archived documents." else "No documents yet.")
        }
        items(matches, key = { it.id }) { DocumentCard(it, today) { open(it) } }
    }
}

@Composable
internal fun DocumentCard(document: Document, today: LocalDate, open: () -> Unit) {
    Card(onClick = open, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                DocumentGlyph()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(document.title, style = MaterialTheme.typography.titleMedium)
                    Text(document.expiry?.takeUnless { document.needsVerification }?.let { date ->
                        val verb = if (date < today) "Expired" else "Expires"
                        "$verb ${date.format(dateDisplay)}"
                    } ?: document.category, style = MaterialTheme.typography.bodyMedium)
                    DocumentStatusBadge(document, today, countdown = true)
                }
            }
            if (!document.archived && !document.needsVerification) {
                document.expiry?.let { expiry ->
                    ExpiryCountdownBar(ChronoUnit.DAYS.between(today, expiry), document.validity(today))
                }
            }
        }
    }
}

@Composable
internal fun DocumentGlyph() {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
        Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) { NavigationGlyph(Destination.DOCUMENTS) }
    }
}

@Composable
internal fun DocumentStatusBadge(document: Document, today: LocalDate, countdown: Boolean = false) {
    val status = document.validity(today)
    val days = document.expiry?.takeUnless { document.needsVerification }?.let { ChronoUnit.DAYS.between(today, it) }
    val label = when {
        document.archived -> "Archived · ${status.label}"
        countdown && days == 0L -> "Expires today"
        countdown && days != null && days > 0L -> if (days == 1L) "1 day left" else "$days days left"
        else -> status.label
    }
    val colors = MaterialTheme.colorScheme
    val color = when (status) {
        Validity.VALID -> colors.secondaryContainer
        Validity.EXPIRED -> colors.errorContainer
        Validity.SOON, Validity.UNVERIFIED -> colors.tertiaryContainer
        Validity.NO_EXPIRY -> colors.surfaceContainerHigh
    }
    Surface(color = color, shape = MaterialTheme.shapes.small) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ReminderSettings(
    documents: List<Document>,
    modifier: Modifier,
    requestNotifications: () -> Unit
) {
    val context = LocalContext.current
    LocalLifecycleOwner.current.lifecycle.currentStateAsState().value
    val enabled = ReminderScheduler.canNotify(context)
    val prefs = remember { context.getSharedPreferences(ReminderScheduler.CHECK_PREFS, 0) }
    var lastCheck by remember { mutableStateOf(prefs.getLong(ReminderScheduler.LAST_CHECK, 0)) }
    androidx.compose.runtime.DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == ReminderScheduler.LAST_CHECK) lastCheck = prefs.getLong(key, 0)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val zone = ZoneId.systemDefault()
    val now = Instant.now()
    val upcoming = documents.flatMap { document ->
        ReminderPlan.forDocument(document, zone).filter { it.time > now }.map { document.title to it.time }
    }.sortedBy { it.second }
    val dateTime = dateTimeDisplay.withZone(zone)
    Column(modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (enabled) "Notifications are enabled." else "Notifications are disabled.")
        if (!enabled) Button(onClick = requestNotifications) { Text("Allow notifications") }
        OutlinedButton(onClick = {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }) { Text("Android notification settings") }
        Text("${upcoming.size} upcoming reminders")
        if (upcoming.isNotEmpty()) {
            Text("Upcoming schedule", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            upcoming.take(12).forEach { (title, time) ->
                Text("$title · ${dateTime.format(time)}", style = MaterialTheme.typography.bodyMedium)
            }
            if (upcoming.size > 12) Text("Showing the next 12 reminders.", style = MaterialTheme.typography.bodySmall)
        }
        Text(if (lastCheck == 0L) "Waiting for the first scheduling check."
            else "Last scheduling check · ${dateTime.format(Instant.ofEpochMilli(lastCheck))}")
        Text("Android may delay reminders during battery saver, Doze, or after a force stop.", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(ButtonDefaults.MinHeight))
    }
}
