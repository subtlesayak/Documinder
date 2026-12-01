package org.documinder.android.calendar

import java.time.Instant
import java.time.LocalDate
import org.documinder.android.data.Document
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarExportTest {
    @Test fun defaultsToPrivateTitleAndOmitsArchivedRecords() {
        val document = Document(title = "Synthetic contract", expiry = LocalDate.of(2030, 8, 5))
        val text = CalendarExport.create(listOf(document, document.copy(title = "Archived", archived = true)), false, Instant.EPOCH)
        assertTrue(text.contains("DTSTART;VALUE=DATE:20300805"))
        assertTrue(text.contains("SUMMARY:Document expires\r\nCLASS:PRIVATE"))
        assertFalse(text.contains("Synthetic contract"))
        assertFalse(text.contains("Archived"))
    }

    @Test fun escapesAndFoldsUtf8WithoutTruncating() {
        val document = Document(title = "😀".repeat(28) + ",;\nEND:VEVENT", expiry = LocalDate.of(2031, 3, 1))
        val text = CalendarExport.create(listOf(document), true)
        assertTrue(text.split("\r\n").all { it.encodeToByteArray().size <= 75 })
        assertTrue(text.replace("\r\n ", "").contains("\\,\\;\\nEND:VEVENT expires"))
    }
}
