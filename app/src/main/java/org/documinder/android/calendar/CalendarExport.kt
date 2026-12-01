package org.documinder.android.calendar

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import org.documinder.android.data.Document

internal object CalendarExport {
    private val timestamp = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

    fun create(documents: List<Document>, includeNames: Boolean, created: Instant = Instant.now()): String =
        buildString {
            append("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Documinder//Expiration Calendar//EN\r\nCALSCALE:GREGORIAN\r\n")
            for (document in documents) {
                if (document.archived || document.needsVerification) continue
                val day = document.expiry ?: continue
                append("BEGIN:VEVENT\r\n")
                appendFolded("UID:${document.id}@documinder.local")
                appendFolded("DTSTAMP:${timestamp.format(created)}")
                appendFolded("DTSTART;VALUE=DATE:${day.format(DateTimeFormatter.BASIC_ISO_DATE)}")
                appendFolded("SUMMARY:${escape(eventTitle(document, includeNames))}")
                append("CLASS:PRIVATE\r\nEND:VEVENT\r\n")
            }
            append("END:VCALENDAR\r\n")
        }

    fun eventTitle(document: Document, includeName: Boolean): String =
        if (includeName) "${document.title} expires" else "Document expires"

    private fun escape(text: String): String = text.replace("\\", "\\\\").replace("\r\n", "\n")
        .replace("\r", "\n").replace("\n", "\\n").replace(",", "\\,").replace(";", "\\;")

    private fun StringBuilder.appendFolded(line: String) {
        var index = 0
        var bytes = 0
        while (index < line.length) {
            val point = line.codePointAt(index)
            val encoded = String(Character.toChars(point))
            val length = encoded.encodeToByteArray().size
            if (bytes + length > 75) {
                append("\r\n ")
                bytes = 1
            }
            append(encoded)
            bytes += length
            index += Character.charCount(point)
        }
        append("\r\n")
    }
}
