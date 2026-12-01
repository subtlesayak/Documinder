package org.documinder.android.recognition

import java.time.LocalDate

internal object Mrz {
    fun passportExpiry(lines: List<TextLine>, today: LocalDate): List<DateCandidate> {
        return lines.zipWithNext().mapNotNull { (first, second) ->
            val top = first.text.filterNot(Char::isWhitespace)
            val bottom = second.text.filterNot(Char::isWhitespace)
            if (!first.sharesLayoutWith(second) || top.length != 44 || !top.startsWith("P<") ||
                bottom.length != 44 || !bottom.all { it in 'A'..'Z' || it in '0'..'9' || it == '<' }
            ) return@mapNotNull null
            if (!checked(bottom.substring(0, 9), bottom[9]) ||
                !checked(bottom.substring(13, 19), bottom[19]) ||
                !checked(bottom.substring(21, 27), bottom[27]) ||
                !checked(bottom.substring(0, 10) + bottom.substring(13, 20) + bottom.substring(21, 43), bottom[43])
            ) return@mapNotNull null
            val digits = bottom.substring(21, 27)
            if (!digits.all { it in '0'..'9' }) return@mapNotNull null
            val yy = digits.take(2).toInt()
            val years = (today.year - 20..today.year + 30).filter { it % 100 == yy }
            val date = years.singleOrNull()?.let { year ->
                DateReader.valid(year, digits.substring(2, 4).toInt(), digits.takeLast(2).toInt())
            } ?: return@mapNotNull null
            DateCandidate(DateField.EXPIRY, date, second.page, 100, "Passport machine-readable zone", digits,
                region = second.region, fromPdfTextLayer = second.fromPdfTextLayer)
        }
    }

    private fun checked(data: String, digit: Char): Boolean {
        val weights = listOf(7, 3, 1)
        val sum = data.mapIndexed { index, char ->
            val value = when (char) {
                in '0'..'9' -> char - '0'
                in 'A'..'Z' -> char - 'A' + 10
                else -> 0
            }
            value * weights[index % weights.size]
        }.sum()
        return digit.digitToIntOrNull() == sum % 10
    }
}
