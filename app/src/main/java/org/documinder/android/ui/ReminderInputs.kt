package org.documinder.android.ui

import android.app.Activity
import android.app.TimePickerDialog
import android.text.format.DateFormat
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val reminderPresets = listOf(30, 7, 1, 0)
private val renewalPresets = mapOf(6 to "6 months", 12 to "1 year", 24 to "2 years")

internal fun reminderDateTime(value: String): LocalDateTime? =
    runCatching { LocalDateTime.parse(value.trim().replace(' ', 'T')) }.getOrNull()
        ?.takeIf { it.year in 1900..9999 }

@Composable
internal fun ReminderOffsetsInput(
    value: String, onChange: (String) -> Unit, modifier: Modifier, error: String?, limit: Int
) {
    var custom by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf(false) }
    val entries = value.split(',').map(String::trim).filter(String::isNotEmpty)
    val selected = entries.mapNotNull(String::toIntOrNull).filter { it in -365..3650 }.toSet()
    fun toggle(days: Int) {
        val remaining = if (days in selected) entries.filterNot { it.toIntOrNull() == days } else entries + days.toString()
        onChange(remaining.joinToString(", "))
    }
    Text("Reminder days", style = MaterialTheme.typography.titleSmall)
    ReminderTimeline(selected, showHeading = false)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (reminderPresets + (selected - reminderPresets.toSet()).sortedDescending()).forEach { days ->
            FilterChip(
                selected = days in selected,
                enabled = days in selected || entries.size < limit,
                onClick = { toggle(days) },
                label = { Text(reminderOffsetLabel(days)) }
            )
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = entries.size < limit, onClick = { custom = true }) { Text("Add custom reminder") }
        TextButton(onClick = { editText = !editText }) { Text(if (editText) "Hide days text" else "Edit days as text") }
    }
    if (editText || error != null) EditorTextField("Days before expiry", value, onChange, modifier, error,
        "Separate days with commas. Use 0 for expiry day and negative numbers for after expiry.")
    if (custom) {
        CustomReminderDialog(
            close = { custom = false },
            add = { days -> if (days !in selected) toggle(days); custom = false }
        )
    }
}

private fun reminderOffsetLabel(days: Int): String = when {
    days == 0 -> "On expiry day"
    days == 1 -> "1 day before"
    days == -1 -> "1 day after"
    days > 0 -> "$days days before"
    else -> "${-days} days after"
}

@Composable
private fun CustomReminderDialog(close: () -> Unit, add: (Int) -> Unit) {
    var input by remember { mutableStateOf("") }
    var after by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }
    val maximum = if (after) 365 else 3650
    val days = input.trim().toIntOrNull()?.takeIf { it in 1..maximum }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Add custom reminder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!after, { after = false }, { Text("Before expiry") })
                    FilterChip(after, { after = true }, { Text("After expiry") })
                }
                EditorTextField("Days", input, { input = it }, Modifier,
                    "Enter a whole number from 1 to $maximum.".takeIf { attempted && days == null },
                    keyboard = KeyboardType.Number)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                attempted = true
                days?.let { add(if (after) -it else it) }
            }) { Text("Add reminder") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } }
    )
}

@Composable
internal fun ReminderTimeInput(
    time: String, onChange: (String) -> Unit, modifier: Modifier, error: String?
) {
    var picker by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf(false) }
    val selected = runCatching { LocalTime.parse(time.trim()) }.getOrNull()
    val display = selected?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { picker = true }) { Text(display?.let { "Reminder time · $it" } ?: "Pick reminder time") }
        TextButton(onClick = { editText = !editText }) { Text(if (editText) "Hide time text" else "Type a time") }
    }
    if (editText || error != null) EditorTextField("Reminder time", time, onChange, modifier, error,
        "Use 24-hour local time, such as 09:00.")
    if (picker) ChooseReminderTime(selected ?: LocalTime.of(9, 0), { onChange(it.toString()) }, { picker = false })
}

@Composable
internal fun SpecificRemindersInput(
    value: String, onChange: (String) -> Unit, modifier: Modifier, error: String?
) {
    var pickingDate by remember { mutableStateOf(false) }
    var chosenDate by remember { mutableStateOf<LocalDate?>(null) }
    var editText by remember { mutableStateOf(false) }
    val entries = value.lines().filter(String::isNotBlank)
    val reminders = entries.mapNotNull(::reminderDateTime).distinct().sorted()
    val display = dateTimeDisplay
    Text("Specific reminders", style = MaterialTheme.typography.titleSmall)
    reminders.forEach { reminder ->
        val label = reminder.format(display)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, Modifier.weight(1f))
            TextButton(
                onClick = { onChange(entries.filterNot { reminderDateTime(it) == reminder }.joinToString("\n")) },
                modifier = Modifier.semantics { contentDescription = "Remove reminder for $label" }
            ) { Text("Remove") }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = entries.size < 50, onClick = { pickingDate = true }) { Text("Add date and time") }
        TextButton(onClick = { editText = !editText }) { Text(if (editText) "Hide reminder text" else "Edit reminders as text") }
    }
    if (editText || error != null) EditorTextField("Specific reminder dates and times", value, onChange, modifier, error,
        "One per line, in local time. Example 2030-01-01 09:00.", singleLine = false)
    if (pickingDate) ChooseDateDialog(LocalDate.now(), { chosenDate = it }, { pickingDate = false })
    chosenDate?.let { day ->
        ChooseReminderTime(LocalTime.of(9, 0), { time ->
            val reminder = day.atTime(time)
            if (reminder !in reminders) onChange((entries + reminder.toString().replace('T', ' ')).joinToString("\n"))
        }, { chosenDate = null })
    }
}

@Composable
internal fun RecurrenceInput(
    value: String, onChange: (String) -> Unit, modifier: Modifier, error: String?
) {
    val months = value.trim().toIntOrNull()
    var custom by remember { mutableStateOf(value.isNotBlank() && months !in renewalPresets) }
    Text("Renewal interval", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        renewalPresets.forEach { (count, label) ->
            FilterChip(months == count, { onChange(count.toString()); custom = false }, { Text(label) })
        }
        if (value.isNotBlank()) TextButton(onClick = { onChange(""); custom = false }) { Text("Clear interval") }
        TextButton(onClick = { custom = !custom }) { Text(if (custom) "Hide custom interval" else "Custom interval") }
    }
    if (custom || error != null) {
        val step = months?.coerceIn(1, 120) ?: 12
        EditorTextField("Renew every (months)", value, onChange, modifier, error, keyboard = KeyboardType.Number)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = step > 1, onClick = { onChange((step - 1).toString()) }) { Text("Decrease months") }
            TextButton(enabled = step < 120, onClick = { onChange((step + 1).toString()) }) { Text("Increase months") }
        }
    }
}

@Composable
private fun ChooseReminderTime(initial: LocalTime, select: (LocalTime) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val onSelect by rememberUpdatedState(select)
    val onClose by rememberUpdatedState(close)
    val theme = if (isSystemInDarkTheme()) android.R.style.Theme_Material_Dialog_Alert
        else android.R.style.Theme_Material_Light_Dialog_Alert
    DisposableEffect(context, theme, initial) {
        val dialog = TimePickerDialog(context, theme, { _, hour, minute -> onSelect(LocalTime.of(hour, minute)) },
            initial.hour, initial.minute, DateFormat.is24HourFormat(context))
        val flags = (context as? Activity)?.window?.attributes?.flags ?: FLAG_SECURE
        if (flags and FLAG_SECURE != 0) dialog.window?.addFlags(FLAG_SECURE)
        dialog.setOnDismissListener { onClose() }
        dialog.show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).text = "Use time"
        onDispose {
            dialog.setOnDismissListener(null)
            dialog.dismiss()
        }
    }
}
