package org.documinder.android.ui

import android.app.DatePickerDialog as PlatformDatePickerDialog
import android.app.Activity
import android.content.DialogInterface
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.GregorianCalendar
import org.documinder.android.R
import org.documinder.android.data.DateOrder

internal val LocalDateOrder = compositionLocalOf { DateOrder.default }

internal val dateDisplay: DateTimeFormatter
    @Composable get() {
        val order = LocalDateOrder.current
        val locale = LocalConfiguration.current.locales[0]
        return remember(order, locale) { order.displayFormatter(locale) }
    }

internal val dateReviewDisplay: DateTimeFormatter
    @Composable get() {
        val order = LocalDateOrder.current
        val locale = LocalConfiguration.current.locales[0]
        return remember(order, locale) { order.reviewFormatter(locale) }
    }

internal val dateTimeDisplay: DateTimeFormatter
    @Composable get() {
        val date = dateDisplay
        val locale = LocalConfiguration.current.locales[0]
        return remember(date, locale) {
            DateTimeFormatterBuilder().append(date).appendLiteral(" · ")
                .appendLocalized(null, FormatStyle.SHORT).toFormatter(locale)
        }
    }

@Composable
internal fun DateOrderSettings(order: DateOrder, select: (DateOrder) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Text("Use this order for dates in the app and to show your preferred scan suggestion first.")
    Column(Modifier.selectableGroup()) {
        DateOrder.entries.forEach { option ->
            Row(
                Modifier.fillMaxWidth().selectable(order == option, role = Role.RadioButton, onClick = { select(option) })
                    .heightIn(min = 48.dp).padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(order == option, onClick = null)
                Column {
                    Text(option.label, style = MaterialTheme.typography.titleMedium)
                    Text(LocalDate.of(2028, 4, 3).format(option.displayFormatter(locale)))
                }
            }
        }
    }
}

@Composable
internal fun ExpiryDateInput(
    label: String,
    input: String,
    onInput: (String) -> Unit,
    date: LocalDate?,
    error: String?,
    modifier: Modifier = Modifier
) {
    val order = LocalDateOrder.current
    val display = dateReviewDisplay
    var picker by remember { mutableStateOf(false) }
    Column {
        OutlinedTextField(input, onInput, modifier.fillMaxWidth(),
            label = { Text(label) },
            supportingText = { Text(error ?: date?.format(display) ?: "Type ${order.example} or YYYY-MM-DD.") },
            singleLine = true,
            isError = error != null)
        OutlinedButton(onClick = { picker = true }) { Text("Pick a date") }
    }
    if (picker) ChooseDateDialog(date, { onInput(order.formatInput(it)) }, { picker = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChooseDateDialog(date: LocalDate?, select: (LocalDate) -> Unit, close: () -> Unit) {
    val size = LocalWindowInfo.current.containerSize
    val compact = with(LocalDensity.current) { size.width.toDp() < 360.dp || size.height.toDp() < 450.dp }
    if (compact) {
        CompactExpiryPicker(date, select, close)
    } else {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
            yearRange = 1900..9999
        )
        DatePickerDialog(
            onDismissRequest = close,
            confirmButton = {
                TextButton(enabled = state.selectedDateMillis != null, onClick = {
                    state.selectedDateMillis?.let {
                        select(Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate())
                    }
                    close()
                }) { Text("Use date") }
            },
            dismissButton = { TextButton(onClick = close) { Text("Cancel") } }
        ) {
            DatePicker(state, Modifier.verticalScroll(rememberScrollState()), showModeToggle = false)
        }
    }
}

@Composable
private fun CompactExpiryPicker(date: LocalDate?, select: (LocalDate) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val theme = if (isSystemInDarkTheme()) R.style.CompactDatePickerDark else R.style.CompactDatePickerLight
    DisposableEffect(context, theme, date) {
        val start = date ?: LocalDate.now()
        val dialog = PlatformDatePickerDialog(context, theme, { _, year, month, day ->
            select(LocalDate.of(year, month + 1, day))
        }, start.year, start.monthValue - 1, start.dayOfMonth)
        dialog.datePicker.minDate = GregorianCalendar(1900, 0, 1).timeInMillis
        dialog.datePicker.maxDate = GregorianCalendar(9999, 11, 31).timeInMillis
        val flags = (context as? Activity)?.window?.attributes?.flags ?: FLAG_SECURE
        if (flags and FLAG_SECURE != 0) dialog.window?.addFlags(FLAG_SECURE)
        dialog.setOnDismissListener { close() }
        dialog.show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).text = "Use date"
        onDispose {
            dialog.setOnDismissListener(null)
            dialog.dismiss()
        }
    }
}
