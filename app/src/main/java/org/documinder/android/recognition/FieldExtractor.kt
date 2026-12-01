package org.documinder.android.recognition

import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

internal class FieldExtractor(
    private val templates: List<DocumentTemplate>,
    private val defaultLabels: Map<DateField, List<String>>,
    private val noExpiryLabels: List<String>
) {
    fun extract(lines: List<TextLine>, today: LocalDate): DocumentRecognition {
        val text = lines.joinToString(" ") { it.text.lowercase(Locale.ROOT) }
        val mrz = Mrz.passportExpiry(lines, today)
        val template = if (mrz.isNotEmpty()) templates.find { it.id == "passport" } ?: classify(text)
            else classify(text)
        val result = mutableListOf<DateCandidate>()
        val labels = lines.map { line -> findLabels(line.text, template) }
        val printedDates = lines.map { DateReader.findPrintedDates(it.text, template.formats) }
        val splitLabels = matchSplitLabels(lines, labels, printedDates)
        val mostRecentStart = mutableMapOf<Pair<Int, Boolean>, List<LocalDate>>()
        val earliestStart = mutableMapOf<Pair<Int, Boolean>, LocalDate>()
        val earliestExpiry = mutableMapOf<Pair<Int, Boolean>, LocalDate>()
        var orderWarning = false
        lines.forEachIndexed { index, line ->
            var previousDateEnd = -1
            for (match in printedDates[index]) {
                val explicit = labels[index].lastOrNull {
                    it.range.first > previousDateEnd && it.range.last < match.range.first
                }
                val split = splitLabels[index].takeIf { previousDateEnd == -1 }
                previousDateEnd = match.range.last
                if (match.interpretations.isEmpty()) continue

                val label = explicit ?: split?.label
                val field = label?.field ?: DateField.UNKNOWN
                val score = (if (explicit != null) 85 else split?.score ?: 10) +
                    ((line.confidence ?: 0f).coerceIn(0f, 1f) * 10).toInt()
                val layout = line.page to line.fromPdfTextLayer
                when (field) {
                    DateField.ISSUE, DateField.DOCUMENT_ISSUE, DateField.EFFECTIVE -> {
                        mostRecentStart[layout] = match.dates
                        earliestStart.merge(layout, match.dates.min(), ::minOf)
                    }
                    DateField.EXPIRY -> {
                        earliestExpiry.merge(layout, match.dates.min(), ::minOf)
                        val starts = mostRecentStart[layout].orEmpty()
                        if (starts.isNotEmpty() && match.dates.any { it < starts.min() }) orderWarning = true
                    }
                    else -> Unit
                }
                val printedValue = line.text.substring(match.range)
                for (interpretation in match.interpretations) {
                    val ambiguousFormat = interpretation.format.takeIf { match.interpretations.size > 1 }
                    result += DateCandidate(field, interpretation.date, line.page, score, label?.text,
                        printedValue, ambiguousFormat, line.region, line.fromPdfTextLayer)
                }
            }
        }
        orderWarning = orderWarning || earliestExpiry.any { (layout, expiry) ->
            earliestStart[layout]?.let { expiry < it } == true
        }
        val all = result + mrz
        val labeledDates = all.asSequence().filter { it.field != DateField.UNKNOWN }
            .map { it.page to it.date }.toSet()
        val candidates = all.filterNot { it.field == DateField.UNKNOWN && (it.page to it.date) in labeledDates }
            .sortedByDescending { it.score }
        return DocumentRecognition(template, candidates, noExpiryLabels.any { containsPhrase(text, it) },
            orderWarning && "order_validity_dates" in template.checks)
    }

    fun locatePdfTableCells(
        lines: List<TextLine>, locate: (Int, IntRange) -> TextLine?
    ): List<TextLine> {
        val template = classify(lines.joinToString(" ") { it.text.lowercase(Locale.ROOT) })
        return lines.flatMapIndexed { index, line ->
            val dates = DateReader.findPrintedDates(line.text, template.formats)
            val labels = findLabels(line.text, template)
            val ranges = when {
                dates.isEmpty() && labels.size > 1 -> labels.map { it.range }
                labels.isEmpty() && dates.size > 1 &&
                    line.text.take(dates.first().range.first).none(Char::isLetterOrDigit) -> dates.map { it.range }
                else -> return@flatMapIndexed listOf(line)
            }
            val cells = ranges.mapNotNull { locate(index, it) }
            if (cells.size == ranges.size) cells else listOf(line)
        }
    }

    private fun classify(text: String): DocumentTemplate {
        val scored = templates.map { template ->
            template to template.keywords.filter { containsPhrase(text, it) }.sumOf { keyword ->
                keyword.split(' ').size * keyword.split(' ').size
            }
        }
        return scored.maxByOrNull { it.second }?.takeIf { it.second > 0 }?.first
            ?: templates.first { it.id == "custom" }
    }

    private data class Label(val field: DateField, val range: IntRange, val text: String)

    private fun findLabels(text: String, template: DocumentTemplate): List<Label> =
        (defaultLabels.keys + template.labels.keys).flatMap { field ->
            (defaultLabels[field].orEmpty() + template.labels[field].orEmpty()).distinct().flatMap { phrase ->
                phraseRegex(phrase).findAll(text).map { Label(field, it.range, it.value) }.toList()
            }
        }.sortedWith(compareBy<Label> { it.range.first }.thenByDescending { it.range.last })
            .fold(mutableListOf<Label>()) { kept, label ->
                if (kept.none { label.range.first >= it.range.first && label.range.first <= it.range.last }) kept += label
                kept
            }

    private data class SplitLabel(val label: Label, val score: Int)
    private data class LabelLink(val labelLine: Int, val dateLine: Int, val distance: Int)

    private fun matchSplitLabels(
        lines: List<TextLine>, labels: List<List<Label>>, dates: List<List<DateMatch>>
    ): Map<Int, SplitLabel> {
        val available = labels.mapIndexedNotNull { index, lineLabels ->
            val lastDateEnd = dates[index].lastOrNull()?.range?.last ?: -1
            val label = lineLabels.singleOrNull { it.range.first > lastDateEnd } ?: return@mapIndexedNotNull null
            index to label
        }.toMap().toMutableMap()
        val openDates = lines.indices.filter { index ->
            val first = dates[index].firstOrNull() ?: return@filter false
            lines[index].text.take(first.range.first).none(Char::isLetterOrDigit)
        }
        val links = openDates.flatMap { dateLine ->
            available.keys.mapNotNull { labelLine ->
                if (labelLine == dateLine) return@mapNotNull null
                spatialDistance(lines[labelLine], lines[dateLine])
                    ?.let { LabelLink(labelLine, dateLine, it) }
            }
        }.sortedBy { it.distance }
        val matches = mutableMapOf<Int, SplitLabel>()
        for (link in links) {
            if (link.dateLine in matches) continue
            val label = available.remove(link.labelLine) ?: continue
            matches[link.dateLine] = SplitLabel(label, score = 75)
        }
        for (dateLine in openDates) {
            if (dateLine in matches || dateLine == 0) continue
            val current = lines[dateLine]
            val previous = lines[dateLine - 1]
            if (current.sharesLayoutWith(previous) &&
                (current.box == null || previous.box == null || current.box == previous.box)
            ) {
                available.remove(dateLine - 1)?.let { matches[dateLine] = SplitLabel(it, score = 60) }
            }
        }
        return matches
    }

    private fun spatialDistance(labelLine: TextLine, dateLine: TextLine): Int? {
        if (!labelLine.sharesLayoutWith(dateLine)) return null
        val label = labelLine.box ?: return null
        val date = dateLine.box ?: return null
        val height = (date.bottom - date.top).coerceAtLeast(1)
        val sameLine = label.right <= date.left && abs(label.top - date.top) <= height
        val above = label.bottom <= date.top && date.top - label.bottom <= height * 2 &&
            label.right >= date.left && label.left <= date.right
        return when {
            sameLine -> date.left - label.right
            above -> date.top - label.bottom + height * 2
            else -> null
        }
    }

    private fun containsPhrase(text: String, phrase: String): Boolean = phraseRegex(phrase).containsMatchIn(text)

    private fun phraseRegex(phrase: String): Regex =
        Regex("(?<![\\p{L}\\d])" + Regex.escape(phrase).replace(" ", "\\E\\s+\\Q") + "(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
}
