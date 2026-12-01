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
        val mostRecentStart = mutableMapOf<Pair<Int, Boolean>, List<LocalDate>>()
        var orderWarning = false
        lines.forEachIndexed { index, line ->
            val dates = DateReader.find(line.text, template.formats)
            dates.forEach { match ->
                val explicit = labels[index].lastOrNull { it.range.last < match.range.first }
                val previous = if (index > 0 && lines[index - 1].sharesLayoutWith(line) &&
                    DateReader.find(lines[index - 1].text, template.formats).isEmpty()
                ) labels[index - 1].lastOrNull() else null
                val spatial = if (explicit == null && line.box != null) spatialLabel(lines, labels, index) else null
                val label = explicit ?: spatial ?: previous
                val field = label?.field ?: DateField.UNKNOWN
                val score = when {
                    explicit != null -> 85
                    spatial != null -> 75
                    previous != null -> 60
                    else -> 10
                } + ((line.confidence ?: 0f).coerceIn(0f, 1f) * 10).toInt()
                val layout = line.page to line.fromPdfTextLayer
                when (field) {
                    DateField.ISSUE, DateField.DOCUMENT_ISSUE, DateField.EFFECTIVE -> mostRecentStart[layout] = match.dates
                    DateField.EXPIRY -> {
                        val starts = mostRecentStart[layout].orEmpty()
                        if (starts.isNotEmpty() && match.dates.any { it < starts.min() }) orderWarning = true
                    }
                    else -> Unit
                }
                val printedValue = line.text.substring(match.range)
                for (interpretation in match.interpretations) {
                    val ambiguousFormat = interpretation.format.takeIf { match.interpretations.size > 1 }
                    result += DateCandidate(field, interpretation.date, line.page, score, label?.text,
                        printedValue, ambiguousFormat)
                }
            }
        }
        val candidates = (result + mrz).sortedByDescending { it.score }
        return DocumentRecognition(template, candidates, noExpiryLabels.any { containsPhrase(text, it) },
            orderWarning && "order_validity_dates" in template.checks)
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

    private fun spatialLabel(lines: List<TextLine>, labels: List<List<Label>>, index: Int): Label? {
        val line = lines[index]
        val box = line.box ?: return null
        val height = (box.bottom - box.top).coerceAtLeast(1)
        return lines.indices.asSequence().filter {
            it != index && lines[it].sharesLayoutWith(line) && labels[it].isNotEmpty()
        }.mapNotNull { candidateIndex ->
            val candidate = lines[candidateIndex].box ?: return@mapNotNull null
            val sameLine = candidate.right <= box.left && abs(candidate.top - box.top) <= height
            val above = candidate.bottom <= box.top && box.top - candidate.bottom <= height * 2 &&
                candidate.right >= box.left && candidate.left <= box.right
            when {
                sameLine -> labels[candidateIndex].last() to (box.left - candidate.right)
                above -> labels[candidateIndex].last() to (box.top - candidate.bottom + height * 2)
                else -> null
            }
        }.minByOrNull { it.second }?.first
    }

    private fun containsPhrase(text: String, phrase: String): Boolean = phraseRegex(phrase).containsMatchIn(text)

    private fun phraseRegex(phrase: String): Regex =
        Regex("(?<![\\p{L}\\d])" + Regex.escape(phrase).replace(" ", "\\E\\s+\\Q") + "(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
}
