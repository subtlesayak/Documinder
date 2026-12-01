package org.documinder.android.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.documinder.android.calendar.CalendarExport
import org.documinder.android.data.Document

@Composable
internal fun CalendarScreen(documents: List<Document>, today: LocalDate, modifier: Modifier, open: (Document) -> Unit) {
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var selectedDay by rememberSaveable { mutableStateOf<Int?>(null) }
    val month = YearMonth.parse(monthText)
    fun showMonth(value: YearMonth) {
        monthText = value.toString()
        selectedDay = null
    }
    val dates = documents.filter { !it.archived && !it.needsVerification && it.expiry?.let(YearMonth::from) == month }
        .sortedBy { it.expiry }
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp().value }
    val showGrid = width >= 376 && configuration.fontScale <= 1.3f
    val day = selectedDay?.takeIf { showGrid }?.let(month::atDay)
    val visible = day?.let { date -> dates.filter { it.expiry == date } } ?: dates
    val name = month.format(DateTimeFormatter.ofPattern("MMMM uuuu", locale))
    LazyColumn(modifier, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showMonth(month.minusMonths(1)) }) { Text("Previous month") }
                    OutlinedButton(onClick = { showMonth(month.plusMonths(1)) }) { Text("Next month") }
                    if (month != YearMonth.from(today)) TextButton(onClick = { showMonth(YearMonth.from(today)) }) { Text("This month") }
                }
                if (showGrid) {
                    val counts = dates.mapNotNull { it.expiry?.dayOfMonth }.groupingBy { it }.eachCount()
                    MonthGrid(month, today, day, counts) { selectedDay = it }
                }
                if (day != null) {
                    Text(day.format(dateDisplay), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { selectedDay = null }) { Text("Show full month") }
                }
                if (visible.isEmpty()) Text(if (day == null) "No expirations this month." else "No expirations on this date.")
                else CalendarActions(visible)
            }
        }
        items(visible, key = { it.id }) { record -> DocumentCard(record, today) { open(record) } }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, today: LocalDate, selected: LocalDate?, counts: Map<Int, Int>, select: (Int) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val firstDay = WeekFields.of(locale).firstDayOfWeek
    val skip = (month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
    val weeks = (skip + month.lengthOfMonth() + 6) / 7
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainerLow, shape = MaterialTheme.shapes.medium) {
        Column {
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { index ->
                    Box(Modifier.weight(1f).heightIn(min = 28.dp), contentAlignment = Alignment.Center) {
                        Text(firstDay.plus(index.toLong()).getDisplayName(TextStyle.NARROW, locale),
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            repeat(weeks) { week ->
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) { column ->
                        val day = week * 7 + column - skip + 1
                        if (day !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                        else {
                            val date = month.atDay(day)
                            val count = counts[day] ?: 0
                            val label = date.format(dateDisplay) +
                                (if (date == today) ", today" else "") +
                                (if (count == 0) "" else if (count == 1) ", 1 expiration" else ", $count expirations")
                            Box(
                                Modifier.weight(1f).heightIn(min = 48.dp)
                                    .selectable(selected == date, role = Role.Button, onClick = { select(day) })
                                    .semantics { contentDescription = label },
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(color = when {
                                    selected == date -> colors.primaryContainer
                                    date == today || count > 0 -> colors.secondaryContainer
                                    else -> colors.surfaceContainerLow
                                }, shape = MaterialTheme.shapes.medium) {
                                    Text(if (count > 0) "$day •" else day.toString(),
                                        Modifier.padding(horizontal = 4.dp, vertical = 5.dp).clearAndSetSemantics {},
                                        style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CalendarActions(documents: List<Document>, canAddSingle: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var export by remember { mutableStateOf(false) }
    var calendar by remember { mutableStateOf(false) }
    var names by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        val data = pending
        pending = null
        if (uri != null && data != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(data) }
                }
                status = "Calendar file saved."
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { status = "Couldn’t save the calendar file." }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { names = false; export = true }) { Text("Export calendar file") }
        if (canAddSingle) OutlinedButton(onClick = { names = false; calendar = true }) { Text("Add to device calendar") }
    }
    OperationStatus(status, error = status?.startsWith("Couldn’t") == true)
    if (export || calendar) {
        AlertDialog(
            onDismissRequest = { calendar = false; export = false },
            title = { Text(if (calendar) "Open your calendar?" else "Export expiration dates?") },
            text = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (calendar) "Your calendar app may sync the event with its account."
                        else "Anyone with the calendar file can read the dates it contains.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(names, { names = it }, Modifier.semantics { contentDescription = "Include document names" })
                        Text("Include document names", Modifier.padding(start = 4.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (calendar) {
                        calendar = false
                        val document = documents.single()
                        val day = requireNotNull(document.expiry)
                        val begin = day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
                        val end = day.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
                        val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
                            .putExtra(CalendarContract.Events.TITLE, CalendarExport.eventTitle(document, names))
                            .putExtra(CalendarContract.Events.ACCESS_LEVEL, CalendarContract.Events.ACCESS_PRIVATE)
                        try { context.startActivity(intent) }
                        catch (_: ActivityNotFoundException) { status = "No calendar app is available." }
                    } else {
                        export = false
                        pending = CalendarExport.create(documents, names)
                        launcher.launch("documinder-expirations.ics")
                    }
                }) { Text(if (calendar) "Open calendar" else "Choose destination") }
            },
            dismissButton = { TextButton(onClick = { calendar = false; export = false }) { Text("Cancel") } }
        )
    }
}
