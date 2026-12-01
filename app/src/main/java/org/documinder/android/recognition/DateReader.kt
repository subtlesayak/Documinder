package org.documinder.android.recognition

import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

internal data class DateInterpretation(val date: LocalDate, val format: DateFormat)
internal data class DateMatch(val range: IntRange, val interpretations: List<DateInterpretation>) {
    val dates: List<LocalDate> get() = interpretations.map { it.date }
}

internal object DateReader {
    private const val datePunctuation = """\h*[-./\u2010-\u2015\u2212]\h*"""
    private const val yearFirstSeparator = """(?:$datePunctuation|\h+)"""
    private val numeric = Regex(
        """(?<![\p{L}\d])(?:(\d{4})$yearFirstSeparator(\d{1,2})$yearFirstSeparator(\d{1,2})|(\d{1,2})$datePunctuation(\d{1,2})$datePunctuation(\d{4}))(?![\p{L}\d])"""
    )
    private data class NamedMonths(val monthNumbers: Map<String, Int>, val pattern: Regex)
    private val localized = ConcurrentHashMap<Locale, NamedMonths>()

    private fun buildNamedMonths(locale: Locale): NamedMonths {
        val months = Month.entries.flatMap { month ->
            listOf(Locale.ENGLISH, Locale.FRENCH, locale).distinct().flatMap { language ->
                listOf(TextStyle.FULL, TextStyle.SHORT, TextStyle.FULL_STANDALONE).map { style ->
                    month.getDisplayName(style, language).trimEnd('.').lowercase(Locale.ROOT) to month.value
                }
            }
        }.toMap() + ("sept" to 9)
        val names = months.keys.filter { it.isNotBlank() }.sortedByDescending { it.length }.joinToString("|", transform = Regex::escape)
        return NamedMonths(months, Regex(
            """(?<![\p{L}\d])(?:(\d{1,2})[. /-]+($names)[. /,-]+(\d{4})|($names)[. /-]+(\d{1,2})[. /,-]+(\d{4}))(?![\p{L}\d])""",
            RegexOption.IGNORE_CASE
        ))
    }

    fun find(text: String, formats: Set<DateFormat>, locale: Locale = Locale.getDefault()): List<DateMatch> =
        findPrintedDates(text, formats, locale).filter { it.interpretations.isNotEmpty() }

    // Invalid printed dates still mark the end of a label's value.
    fun findPrintedDates(text: String, formats: Set<DateFormat>, locale: Locale = Locale.getDefault()): List<DateMatch> {
        val monthNames = if (DateFormat.WORD_MONTH in formats) localized.computeIfAbsent(locale, ::buildNamedMonths) else null
        val ascii = text.map { ch -> ch.digitToIntOrNull()?.digitToChar() ?: ch }.joinToString("")
        val numbers = numeric.findAll(ascii).map { match ->
            val yearFirst = match.groups[1] != null
            val first = if (yearFirst) 1 else 4
            val a = match.groupValues[first].toInt()
            val b = match.groupValues[first + 1].toInt()
            val c = match.groupValues[first + 2].toInt()
            val options = if (yearFirst) {
                listOfNotNull(valid(a, b, c)?.takeIf { DateFormat.ISO in formats }
                    ?.let { DateInterpretation(it, DateFormat.ISO) })
            } else {
                listOfNotNull(
                    valid(c, b, a)?.takeIf { DateFormat.DMY in formats }?.let { DateInterpretation(it, DateFormat.DMY) },
                    valid(c, a, b)?.takeIf { DateFormat.MDY in formats }?.let { DateInterpretation(it, DateFormat.MDY) }
                ).distinctBy { it.date }
            }
            DateMatch(match.range, options)
        }
        val words = if (monthNames != null) monthNames.pattern.findAll(ascii).mapNotNull { match ->
            val parts = match.groupValues
            val dayFirst = parts[1].isNotEmpty()
            val monthToken = parts[if (dayFirst) 2 else 4].lowercase(Locale.ROOT)
            val month = monthNames.monthNumbers[monthToken] ?: return@mapNotNull null
            val day = parts[if (dayFirst) 1 else 5].toInt()
            val year = parts[if (dayFirst) 3 else 6].toInt()
            DateMatch(match.range, listOfNotNull(valid(year, month, day)?.let { DateInterpretation(it, DateFormat.WORD_MONTH) }))
        } else emptySequence()
        return (numbers + words).sortedBy { it.range.first }.toList()
    }

    fun valid(year: Int, month: Int, day: Int): LocalDate? =
        if (year in 1900..9999) runCatching { LocalDate.of(year, month, day) }.getOrNull() else null
}
