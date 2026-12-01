package org.documinder.android.recognition

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldExtractorTest {
    private val today = LocalDate.of(2027, 1, 1)
    private val labels = mapOf(
        DateField.BIRTH to listOf("date of birth"),
        DateField.ISSUE to listOf("issue date", "date of issue"),
        DateField.DOCUMENT_ISSUE to listOf("document issue date"),
        DateField.APPLICATION_ISSUE to listOf("application issue date", "date of issue of application"),
        DateField.APPLICATION_SUBMITTED to listOf("application submission date"),
        DateField.APPLICATION_EXPIRY to listOf("application valid until"),
        DateField.EXPIRY to listOf("expiry date", "valid until"),
        DateField.EFFECTIVE to listOf("valid from"),
        DateField.RENEWAL to listOf("renewal date")
    )
    private val extractor = FieldExtractor(
        listOf(
            DocumentTemplate("insurance", "Insurance", listOf("insurance", "policy number")),
            DocumentTemplate("passport", "Passport", listOf("passport")),
            DocumentTemplate("custom", "Other", emptyList())
        ),
        labels,
        listOf("does not expire")
    )

    @Test fun classificationAndMultipleValidityPeriods() {
        val result = read(
            "SYNTHETIC INSURANCE", "Policy number TEST123",
            "Date of birth 13/05/1990", "Valid from 2027-01-01 Valid until 2027-04-01",
            "Valid from 2027-04-02 Valid until 2027-08-01", "Renewal date 2028-01-01"
        )
        assertEquals("insurance", result.template.id)
        assertEquals(setOf("2027-04-01", "2027-08-01"), result.expiryOptions.map { it.date.toString() }.toSet())
        assertTrue(result.candidates.any { it.field == DateField.BIRTH })
        assertTrue(result.candidates.any { it.field == DateField.RENEWAL })
        assertFalse(result.dateOrderWarning)
    }

    @Test fun ambiguityIsPreserved() {
        val result = read("Expiry date 03/04/2028")
        assertEquals(listOf("2028-04-03", "2028-03-04"), result.expiryOptions.map { it.date.toString() })
        assertEquals(listOf(DateFormat.DMY, DateFormat.MDY), result.expiryOptions.map { it.ambiguousFormat })
        assertTrue(result.expiryOptions.all { it.sourceLabel == "Expiry date" && it.printedValue == "03/04/2028" })
    }

    @Test fun identicalAndUnambiguousDatesDoNotNeedAnOrderChoice() {
        val result = read("Expiry date 04/04/2028", "Document issue date 27/04/2027")
        assertEquals(listOf("2028-04-04"), result.expiryOptions.map { it.date.toString() })
        assertEquals("2027-04-27", result.candidates.single { it.field == DateField.DOCUMENT_ISSUE }.date.toString())
        assertTrue(result.candidates.all { it.ambiguousFormat == null })
        val monthFirst = DateReader.find("03/04/2028", setOf(DateFormat.MDY)).single()
        assertEquals(listOf(LocalDate.of(2028, 3, 4)), monthFirst.dates)
    }

    @Test fun documentIssueAndApplicationDatesKeepTheirPrintedLabels() {
        val result = read(
            "DOCUMENT ISSUE DATE 2027-01-04 / APPLICATION ISSUE DATE 2027-02-05",
            "Date of issue of application 2027-02-06",
            "Application submission date 2027-01-31",
            "Application valid until 2027-10-01",
            "Valid until 2027-09-01",
            "Issue date 2027-01-04"
        )
        val byValue = result.candidates.associateBy { it.printedValue to it.sourceLabel }
        assertEquals(DateField.DOCUMENT_ISSUE, byValue.getValue("2027-01-04" to "DOCUMENT ISSUE DATE").field)
        assertEquals(DateField.ISSUE, byValue.getValue("2027-01-04" to "Issue date").field)
        assertEquals(DateField.APPLICATION_ISSUE, byValue.getValue("2027-02-05" to "APPLICATION ISSUE DATE").field)
        assertEquals(DateField.APPLICATION_ISSUE, byValue.getValue("2027-02-06" to "Date of issue of application").field)
        assertEquals(DateField.APPLICATION_SUBMITTED, byValue.getValue("2027-01-31" to "Application submission date").field)
        assertEquals(DateField.APPLICATION_EXPIRY, byValue.getValue("2027-10-01" to "Application valid until").field)
        assertEquals(listOf("2027-09-01"), result.expiryOptions.map { it.printedValue })
        assertFalse(result.dateOrderWarning)
    }

    @Test fun invalidDatesAndLeapYears() {
        val result = read("Expiry date 29 February 2027", "Expiry date 29 Feb 2028", "Expiry date 2028-04-31")
        assertEquals(listOf(LocalDate.of(2028, 2, 29)), result.expiryOptions.map { it.date })
    }

    @Test fun paddedAndUnicodeDateSeparatorsPreservePrintedEvidence() {
        val printed = "27\u00a0/ 04 / 2032"
        val result = read("Expiry date: $printed", "Issue date: 2028–05–13")
        val expiry = result.expiryOptions.single()
        assertEquals(LocalDate.of(2032, 4, 27), expiry.date)
        assertEquals(printed, expiry.printedValue)
        assertEquals(LocalDate.of(2028, 5, 13), result.candidates.single { it.field == DateField.ISSUE }.date)
        assertTrue(DateReader.find("Reference: 27 04 2032", DateFormat.entries.toSet()).isEmpty())
        assertTrue(DateReader.find("Expiry date: 31 / 04 / 2032", DateFormat.entries.toSet()).isEmpty())
    }

    @Test fun parsesLocalizedMonthNamesAndNonAsciiDigits() {
        for (locale in listOf(Locale.FRANCE, Locale.UK)) {
            val dates = DateReader.find("Expiration ٢٩ févr. ٢٠٢٨", setOf(DateFormat.WORD_MONTH), locale)
            assertEquals(LocalDate.of(2028, 2, 29), dates.single().dates.single())
        }
    }

    @Test fun explicitNoExpiryKeepsUnlabeledDatesOutOfExpiry() {
        val result = read("This document DOES NOT EXPIRE.", "31 Dec 2030")
        assertTrue(result.explicitNoExpiry)
        assertTrue(result.expiryOptions.isEmpty())
        assertEquals(DateField.UNKNOWN, result.candidates.single().field)
    }

    @Test fun usesSpatialNeighborWithinTheSamePage() {
        val result = extractor.extract(listOf(
            TextLine("2028-11-26", TextBox(200, 20, 300, 40)),
            TextLine("Expiry date", TextBox(100, 20, 190, 40)),
            TextLine("2028-11-30", TextBox(200, 20, 300, 40), page = 1)
        ), today)
        assertEquals("2028-11-26", result.expiryOptions.single().date.toString())
        assertEquals("Expiry date", result.expiryOptions.single().sourceLabel)
        assertEquals(DateField.UNKNOWN, result.candidates.last().field)
    }

    @Test fun selectableLabelsCannotClaimDatesInTheRasterLayout() {
        val result = extractor.extract(listOf(
            TextLine("Expiry date", TextBox(100, 20, 190, 40), fromPdfTextLayer = true),
            TextLine("2028-11-26", TextBox(200, 20, 300, 40))
        ), today)
        assertTrue(result.expiryOptions.isEmpty())
        assertEquals(DateField.UNKNOWN, result.candidates.single().field)
    }

    @Test fun aLabelAppliesToTheNextPrintedDateOnly() {
        val result = read("Expiry date 03/04/2032 Printed 28/04/2032 Issue date 27/04/2028")
        assertEquals(setOf(LocalDate.of(2032, 4, 3), LocalDate.of(2032, 3, 4)), result.expiryOptions.map { it.date }.toSet())
        val printed = result.candidates.single { it.printedValue == "28/04/2032" }
        assertEquals(DateField.UNKNOWN, printed.field)
        assertEquals(null, printed.sourceLabel)
        assertEquals("Issue date", result.candidates.single { it.field == DateField.ISSUE }.sourceLabel)
    }

    @Test fun anInvalidPrintedDateStillEndsTheLabel() {
        val result = read("Expiry date 31/04/2032 Printed 28/04/2032",
            "Issue date 29 February 2031 Printed 1 March 2031")
        assertTrue(result.expiryOptions.isEmpty())
        assertEquals(listOf(DateField.UNKNOWN, DateField.UNKNOWN), result.candidates.map { it.field })
    }

    @Test fun aSplitLabelBelongsToTheNearestDateEvenWhenReadOutOfOrder() {
        val result = extractor.extract(listOf(
            TextLine("2032-04-28", TextBox(300, 20, 400, 40)),
            TextLine("Expiry date", TextBox(20, 20, 110, 40)),
            TextLine("2032-04-27", TextBox(130, 20, 230, 40))
        ), today)
        assertEquals(LocalDate.of(2032, 4, 27), result.expiryOptions.single().date)
        assertEquals(DateField.UNKNOWN, result.candidates.single { it.date == LocalDate.of(2032, 4, 28) }.field)
    }

    @Test fun flattenedPdfTableUsesCellPositions() {
        val lines = listOf(
            TextLine("Document issue date Expiry date", fromPdfTextLayer = true),
            TextLine("27/04/2034 28/04/2035", fromPdfTextLayer = true)
        )
        val positioned = extractor.locatePdfTableCells(lines) { row, range ->
            val left = if (range.first == 0) 48 else 344
            val top = 40 + row * 25
            lines[row].copy(text = lines[row].text.substring(range), box = TextBox(left, top, left + 100, top + 14))
        }
        val result = extractor.extract(positioned, today)
        assertEquals(LocalDate.of(2034, 4, 27), result.candidates.single { it.field == DateField.DOCUMENT_ISSUE }.date)
        assertEquals(LocalDate.of(2035, 4, 28), result.expiryOptions.single().date)

        val withoutPositions = extractor.locatePdfTableCells(lines) { _, _ -> null }
        assertEquals(lines, withoutPositions)
        val unresolved = extractor.extract(withoutPositions, today)
        assertTrue(unresolved.expiryOptions.isEmpty())
        assertEquals(2, unresolved.candidates.count { it.field == DateField.UNKNOWN })
    }

    @Test fun labeledDatesRemoveUnlabeledDuplicatesOnTheSamePage() {
        val result = extractor.extract(listOf(
            TextLine("Issue date 2034-04-27"),
            TextLine("Printed 2034-04-27"),
            TextLine("Printed 2034-04-27", page = 1)
        ), today)
        assertEquals(2, result.candidates.size)
        assertEquals(1, result.candidates.single { it.field == DateField.UNKNOWN }.page)
    }

    @Test fun suspiciousDateOrderPromptsReview() {
        assertTrue(read("Issue date 2028-10-29", "Expiry date 2027-10-29").dateOrderWarning)
        assertTrue(read("Expiry date 2027-10-29", "Issue date 2028-10-29").dateOrderWarning)
        assertFalse(read("Issue date 2027-10-29", "Expiry date 2028-10-29").dateOrderWarning)
    }

    @Test fun checkedPassportMrzAndTamperedChecksum() {
        val first = "P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<"
        val second = "L898902C36UTO7408122F1204159ZE184226B<<<<<10"
        val result = read(first, second)
        assertEquals("passport", result.template.id)
        assertEquals(LocalDate.of(2012, 4, 15), result.expiryOptions.single().date)
        assertTrue(read(first, second.dropLast(1) + "9").expiryOptions.isEmpty())
    }

    private fun read(vararg lines: String) = extractor.extract(lines.map { TextLine(it) }, today)
}
