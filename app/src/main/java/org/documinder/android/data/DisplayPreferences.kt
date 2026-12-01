package org.documinder.android.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlinx.coroutines.flow.map

internal enum class DateOrder(val label: String, val example: String, private val pattern: String, private val inputPattern: String) {
    DAY_FIRST("Day first", "DD/MM/YYYY", "d MMMM uuuu", "d/M/uuuu"),
    MONTH_FIRST("Month first", "MM/DD/YYYY", "MMMM d, uuuu", "M/d/uuuu");

    private val inputFormatter = DateTimeFormatter.ofPattern(inputPattern, Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)

    fun displayFormatter(locale: Locale): DateTimeFormatter = DateTimeFormatter.ofPattern(pattern, locale)

    fun formatInput(date: LocalDate): String = date.format(inputFormatter)

    fun parseInput(value: String): LocalDate? {
        val input = value.trim()
        val formatter = if ('/' in input) inputFormatter else DateTimeFormatter.ISO_LOCAL_DATE
        return runCatching { LocalDate.parse(input, formatter) }.getOrNull()?.takeIf { it.year in 1900..9999 }
    }

    companion object {
        val default = DAY_FIRST
    }
}

private val Context.displayStore by preferencesDataStore("display")

internal class DisplayPreferences(context: Context) {
    private val store = context.displayStore
    private val dateOrder = stringPreferencesKey("date_order")
    private val deviceColors = booleanPreferencesKey("use_device_colors")
    val order = store.data.map { settings ->
        DateOrder.entries.find { it.name == settings[dateOrder] } ?: DateOrder.default
    }
    val useDeviceColors = store.data.map { it[deviceColors] ?: false }

    suspend fun setDeviceColors(enabled: Boolean) {
        store.edit { it[deviceColors] = enabled }
    }

    suspend fun setOrder(order: DateOrder) {
        store.edit { it[dateOrder] = order.name }
    }
}
