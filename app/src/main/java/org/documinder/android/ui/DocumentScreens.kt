package org.documinder.android.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.documinder.android.data.Document
import org.documinder.android.data.Profile
import org.documinder.android.data.UserTemplate
import org.documinder.android.recognition.DateField

private val knownDateLabels = DateField.entries.filterNot { it == DateField.UNKNOWN }.map { it.label }.toSet()

private fun displayField(label: String, value: String, format: DateTimeFormatter): String {
    if (label !in knownDateLabels) return value
    return runCatching { LocalDate.parse(value).format(format) }.getOrDefault(value)
}

@Composable
internal fun DocumentEditor(
    draft: DocumentDraft,
    modifier: Modifier,
    profiles: List<Profile>,
    templates: List<UserTemplate>,
    existing: List<Document>,
    saving: Boolean,
    save: (Document) -> Unit
) = key(draft) {
    val document = draft.original
    val dateOrder = draft.dateInput?.first ?: LocalDateOrder.current
    val date = draft.dateText(dateOrder)
    var title by draft::title
    var category by draft::category
    var notes by draft::notes
    var expires by draft::expires
    var remind by draft::remind
    var offsets by draft::offsets
    var time by draft::time
    var profile by draft::profile
    var verification by draft::verification
    var tags by draft::tags
    var renewal by draft::renewal
    var recurrence by draft::recurrence
    var customDates by draft::customDates
    var fields by draft::fields
    var attempted by draft::attempted
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    fun focus(field: String): Modifier = Modifier.focusRequester(requesters.getOrPut(field) { FocusRequester() })

    val expiry = if (expires) dateOrder.parseInput(date) else null
    val parsedOffsets = offsets.split(",").map { it.trim().toIntOrNull() }
    val reminderOffsets = if (expires && remind) parsedOffsets.filterNotNull().toSet() else emptySet()
    val validOffsets = parsedOffsets.size <= 100 && parsedOffsets.all { it != null && it in -365..3650 }
    val reminderTime = runCatching { LocalTime.parse(time.trim()) }
        .getOrNull()?.takeIf { it.second == 0 && it.nano == 0 }
    val parsedDates = customDates.lines().map(String::trim).filter(String::isNotEmpty).map { raw ->
        runCatching { LocalDateTime.parse(raw.replace(' ', 'T')) }.getOrNull()?.takeIf { it.year in 1900..9999 }
    }
    val parsedTags = tags.split(',').map(String::trim).filter(String::isNotEmpty).toSet()
    val months = recurrence.trim().toIntOrNull()
    val errors = buildMap {
        if (title.isBlank()) put("title", "Enter a document name.")
        else if (title.trim().length > 500) put("title", "Use 500 characters or fewer.")
        if (category.isBlank()) put("category", "Enter a category.")
        else if (category.trim().length > 160) put("category", "Use 160 characters or fewer.")
        if (expires && expiry == null) put("expiry", "Enter a valid date in ${dateOrder.example} or YYYY-MM-DD.")
        if (expires && remind && !validOffsets) put("offsets", "Enter up to 100 numbers from −365 to 3650, separated by commas.")
        if (expires && remind && reminderTime == null) put("time", "Enter a time in 24-hour format, such as 09:00.")
        if (parsedTags.size > 30 || parsedTags.any { it.length > 80 }) put("tags", "Use up to 30 tags of 80 characters each.")
        if (parsedDates.size > 50 || parsedDates.any { it == null }) put("dates", "Enter up to 50 dates and times, one per line. Use YYYY-MM-DD HH:MM.")
        if (recurrence.isNotBlank() && (months == null || months !in 1..120)) put("recurrence", "Enter a whole number from 1 to 120.")
        if (renewal.length > 10_000) put("renewal", "Use 10,000 characters or fewer.")
        fields.toSortedMap().forEach { (label, value) ->
            if (value.length > 1000) put("field:$label", "Use 1,000 characters or fewer.")
        }
        if (notes.length > 50_000) put("notes", "Use 50,000 characters or fewer.")
    }
    fun error(field: String): String? = errors[field].takeIf { attempted }
    val duplicate = title.isNotBlank() && existing.any { candidate ->
        candidate.id != document.id && candidate.title.equals(title.trim(), true) &&
            candidate.category.equals(category.trim(), true) && candidate.expiry == expiry
    }

    Column(
        modifier.imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        EditorTextField("Document name", title, { title = it }, focus("title"), error("title"))
        EditorTextField("Category", category, { category = it }, focus("category"), error("category"))
        if (templates.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                templates.forEach { template ->
                    FilterChip(category == template.name, {
                        category = template.name
                        if (offsets.isBlank()) offsets = template.reminders.sortedDescending().joinToString()
                        if (renewal.isBlank()) renewal = template.instructions
                        fields = fields + template.fields.filterNot { it in fields }
                            .take((40 - fields.size).coerceAtLeast(0)).associateWith { "" }
                    }, { Text(template.name) })
                }
            }
        }
        if (duplicate) Text("A document with this name, category and expiry already exists.", color = MaterialTheme.colorScheme.tertiary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(expires, { expires = true; verification = false }, { Text("Expires on a date") })
            FilterChip(!expires && !verification, { expires = false; verification = false }, { Text("No expiry") })
            FilterChip(verification, { expires = false; verification = true }, { Text("Verify later") })
        }
        if (expires) {
            ExpiryDateInput("Expiry date", date, { draft.dateInput = dateOrder to it }, expiry, error("expiry"), focus("expiry"))
            FilterChip(remind, {
                remind = !remind
                if (remind && offsets.isBlank()) {
                    offsets = (Document.presets.entries.firstOrNull { it.key.equals(category.trim(), true) }?.value
                        ?: Document.presets.getValue("Other")).sortedDescending().joinToString(", ")
                }
            }, { Text("Local reminders") })
            if (remind) {
                EditorTextField("Days before expiry", offsets, { offsets = it }, focus("offsets"), error("offsets"),
                    "Separate days with commas. Use 0 for expiry day and negative numbers for overdue reminders.")
                EditorTextField("Reminder time", time, { time = it }, focus("time"), error("time"),
                    "Use 24-hour local time, such as 09:00.")
            }
        }
        if (profiles.isNotEmpty()) {
            Text("Profile", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(profile == null, { profile = null }, { Text("None") })
                profiles.forEach { item ->
                    FilterChip(profile == item.id, { profile = item.id }, { Text(item.name) })
                }
            }
        }
        EditorTextField("Tags", tags, { tags = it }, focus("tags"), error("tags"), "Separate tags with commas.", singleLine = false)
        EditorTextField("Specific reminder dates and times", customDates, { customDates = it }, focus("dates"), error("dates"),
            "One per line, in local time. Example 2030-01-01 09:00.", singleLine = false)
        EditorTextField("Renew every (months)", recurrence, { recurrence = it }, focus("recurrence"), error("recurrence"),
            "Optional. Used to suggest the next date when you renew.")
        EditorTextField("Renewal instructions", renewal, { renewal = it }, focus("renewal"), error("renewal"), singleLine = false)
        fields.toSortedMap().forEach { (label, value) ->
            EditorTextField(label, value, { fields = fields + (label to it) }, focus("field:$label"),
                error("field:$label"), singleLine = false)
        }
        EditorTextField("Notes", notes, { notes = it }, focus("notes"), error("notes"), singleLine = false, minLines = 3)
        if (draft.attachment != null) {
            Text("The scanned file will be attached with encryption.")
            TextButton(enabled = !saving, onClick = { draft.attachment = null }) { Text("Save metadata only") }
        }
        Button(enabled = !saving, onClick = {
            attempted = true
            val firstError = errors.keys.firstOrNull()
            if (firstError != null) {
                requesters.getValue(firstError).requestFocus()
            } else {
                val effectiveTime = reminderTime ?: document.reminderTime
                val scheduleChanged = expiry != document.expiry ||
                    reminderOffsets != document.reminderOffsets || effectiveTime != document.reminderTime ||
                    parsedDates.filterNotNull().toSet() != document.customReminders
                save(document.copy(
                    title = title.trim(), category = category.trim(), expiry = expiry, notes = notes.trim(),
                    reminderOffsets = reminderOffsets, reminderTime = effectiveTime,
                    scheduleToken = if (scheduleChanged) UUID.randomUUID().toString() else document.scheduleToken,
                    editedAt = System.currentTimeMillis(), profileId = profile, tags = parsedTags,
                    renewalInstructions = renewal.trim(), recurrenceMonths = months,
                    customReminders = parsedDates.filterNotNull().toSet(), needsVerification = verification,
                    fields = fields.mapValues { it.value.trim() }
                ))
            }
        }) { Text(if (saving) "Saving…" else "Save document") }
    }
}

@Composable
private fun EditorTextField(
    label: String,
    value: String,
    change: (String) -> Unit,
    modifier: Modifier,
    error: String?,
    hint: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1
) {
    val support = error ?: hint
    OutlinedTextField(value, change, modifier.fillMaxWidth(), label = { Text(label) },
        supportingText = support?.let { { Text(it) } },
        singleLine = singleLine, minLines = minLines, isError = error != null)
}

@Composable
internal fun DocumentDetail(
    document: Document,
    today: LocalDate,
    modifier: Modifier,
    profile: Profile?,
    edit: () -> Unit,
    renew: () -> Unit,
    save: (Document) -> Unit,
    remove: (Document) -> Unit,
    attachments: @Composable () -> Unit
) {
    var confirm by remember(document.id) { mutableStateOf(false) }
    val context = LocalContext.current
    var portal by remember(document.id) { mutableStateOf(false) }
    var portalError by remember(document.id) { mutableStateOf(false) }
    val expiry = document.expiry
    val days = expiry?.let { ChronoUnit.DAYS.between(today, it) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DocumentGlyph()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(document.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                Text(listOfNotNull(document.category, profile?.name).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        DocumentStatusBadge(document, today)
        if (expiry != null && days != null && !document.needsVerification) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (days < 0) "Expired" else "Expiry date", style = MaterialTheme.typography.labelLarge)
                    Text(when {
                        days == 0L -> "Expires today"
                        days == -1L -> "Expired yesterday"
                        days < 0 -> "${-days} days overdue"
                        days == 1L -> "1 day remaining"
                        else -> "$days days remaining"
                    }, style = MaterialTheme.typography.headlineSmall)
                    Text(expiry.format(dateDisplay))
                }
            }
        }
        if (document.tags.isNotEmpty()) Text(document.tags.sorted().joinToString(" · "))
        document.fields.toSortedMap().filterValues(String::isNotBlank).forEach { (label, value) ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.labelLarge)
                Text(displayField(label, value, dateDisplay))
            }
        }
        Button(onClick = edit) { Text("Edit document") }

        val reminderCount = (if (expiry != null) document.reminderOffsets.size else 0) + document.customReminders.size
        DetailSection("Reminders", if (reminderCount == 0) "No reminders scheduled" else "$reminderCount scheduled") {
            if (reminderCount == 0) Text("Add reminders when you edit this document.")
            if (expiry != null && document.reminderOffsets.isNotEmpty()) {
                val displayTime = document.reminderTime.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
                document.reminderOffsets.sortedDescending().forEach { offset ->
                    val date = expiry.minusDays(offset.toLong()).format(dateDisplay)
                    Text(when {
                        offset == 0 -> "$date at $displayTime · Expiry day"
                        offset < 0 -> "$date at $displayTime · ${-offset} days after expiry"
                        else -> "$date at $displayTime · $offset days before expiry"
                    })
                }
            }
            document.customReminders.sorted().forEach { Text(it.format(dateTimeDisplay)) }
        }
        DetailSection("Attachments", "Preview or manage files", attachments)
        if (document.notes.isNotBlank()) DetailSection("Notes", "View document notes") { Text(document.notes) }
        if (!document.archived && !document.needsVerification && expiry != null) CalendarActions(listOf(document), canAddSingle = true)
        if (!document.archived) {
            Text("Renewal", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            if (document.renewalInstructions.isNotBlank()) Text(document.renewalInstructions)
            OutlinedButton(onClick = renew) { Text("Mark as renewed") }
            if (document.renewalPortal?.startsWith("https://") == true)
                OutlinedButton(onClick = { portal = true }) { Text("Open renewal portal") }
            if (portalError) Text("No browser is available.")
        }
        if (document.history.isNotEmpty()) DetailSection("Renewal history",
            if (document.history.size == 1) "1 previous version" else "${document.history.size} previous versions") {
            var expanded by remember(document.id, document.history.size) { mutableStateOf<Int?>(null) }
            document.history.asReversed().forEachIndexed { index, version ->
                Text("Renewed ${version.renewedOn.format(dateDisplay)}", style = MaterialTheme.typography.titleSmall)
                Text("${version.title} · ${version.category}")
                Text(when {
                    version.needsVerification -> "Previous expiry needed verification"
                    version.expiry != null -> "Previous expiry · ${version.expiry.format(dateDisplay)}"
                    else -> "Previous version had no expiry"
                })
                TextButton(onClick = { expanded = if (expanded == index) null else index }) {
                    Text(if (expanded == index) "Hide previous details" else "View previous details")
                }
                if (expanded == index) {
                    version.fields.toSortedMap().filterValues(String::isNotBlank).forEach { (label, value) ->
                        Text("$label · ${displayField(label, value, dateDisplay)}")
                    }
                    if (version.tags.isNotEmpty()) Text(version.tags.sorted().joinToString(" · "))
                    version.reminderTime?.let { time ->
                        val timeLabel = time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
                        version.reminderOffsets.sortedDescending().forEach { offset ->
                            val timing = when {
                                offset == 0 -> "Expiry day"
                                offset > 0 -> "$offset days before expiry"
                                else -> "${-offset} days after expiry"
                            }
                            Text("$timing · $timeLabel")
                        }
                    }
                    version.customReminders.sorted().forEach {
                        Text(it.format(dateTimeDisplay))
                    }
                    if (version.notes.isNotBlank()) Text(version.notes)
                    if (version.renewalInstructions.isNotBlank()) Text(version.renewalInstructions)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                save(document.copy(
                    id = UUID.randomUUID().toString(), scheduleToken = UUID.randomUUID().toString(),
                    title = "${document.title.take(490)} (copy)", reminderOffsets = emptySet(), customReminders = emptySet(),
                    history = emptyList(), editedAt = System.currentTimeMillis()
                ))
            }) { Text("Duplicate") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                save(document.copy(archived = !document.archived, editedAt = System.currentTimeMillis()))
            }) { Text(if (document.archived) "Restore" else "Archive") }
            TextButton(onClick = { confirm = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (portal) AlertDialog(
        onDismissRequest = { portal = false },
        title = { Text("Open the official renewal portal?") },
        text = { Text("This opens your browser. Documinder sends no document details.") },
        confirmButton = { TextButton(onClick = {
            portal = false
            val uri = document.renewalPortal?.let(Uri::parse)
            if (uri?.scheme == "https" && !uri.host.isNullOrBlank()) {
                try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                catch (_: ActivityNotFoundException) { portalError = true }
            }
        }) { Text("Open browser") } },
        dismissButton = { TextButton(onClick = { portal = false }) { Text("Cancel") } }
    )
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Delete this document?") },
        text = { Text("The document and its reminders will be removed from this device.") },
        confirmButton = { TextButton(onClick = { confirm = false; remove(document) }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
}

@Composable
private fun DetailSection(title: String, summary: String, content: @Composable () -> Unit) {
    var expanded by remember(title) { mutableStateOf(false) }
    Surface(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth().semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodyMedium)
            }
            Text(if (expanded) "−" else "+", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge)
        }
    }
    if (expanded) Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
internal fun RenewDialog(document: Document, today: LocalDate, close: () -> Unit, save: (Document) -> Unit) {
    val order = LocalDateOrder.current
    val suggested = document.recurrenceMonths?.let { months -> document.expiry?.plusMonths(months.toLong()) }
    var input by remember(document.id, order) {
        mutableStateOf(suggested?.takeIf { it >= today && it.year in 1900..9999 }?.let(order::formatInput).orEmpty())
    }
    val date = order.parseInput(input)
    val error = when {
        input.isBlank() -> null
        date == null -> "Enter a valid date in ${order.example} or YYYY-MM-DD."
        date < today -> "Choose today or a future date."
        date == document.expiry -> "Choose a different expiry date."
        else -> null
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Mark as renewed") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Confirm the new expiry date. The previous version stays in renewal history.")
                ExpiryDateInput("New expiry date", input, { input = it }, date, error)
            }
        },
        confirmButton = { TextButton(enabled = date != null && error == null, onClick = { if (date != null) save(document.renew(date, today)) }) {
            Text("Save renewal")
        } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } }
    )
}
