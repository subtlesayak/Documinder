package org.documinder.android.recognition

import java.time.LocalDate

internal data class TextBox(val left: Int, val top: Int, val right: Int, val bottom: Int)

// Fractions of the page or image after the rotation used for recognition.
internal data class ScanRegion(
    val left: Float, val top: Float, val right: Float, val bottom: Float, val rotation: Int
)
internal data class TextLine(
    val text: String, val box: TextBox? = null, val confidence: Float? = null,
    val page: Int = 0, val fromPdfTextLayer: Boolean = false, val region: ScanRegion? = null
) {
    fun sharesLayoutWith(other: TextLine) = page == other.page && fromPdfTextLayer == other.fromPdfTextLayer
}
internal enum class DateField(val label: String) {
    BIRTH("Date of birth"), ISSUE("Issue date"), DOCUMENT_ISSUE("Document issue date"),
    EXPIRY("Expiry date"), RENEWAL("Renewal date"),
    APPLICATION_ISSUE("Application issue date"), APPLICATION_SUBMITTED("Application submission date"),
    APPLICATION_EXPIRY("Application expiry date"),
    EFFECTIVE("Effective date"), GRACE("Grace period end"), NOTICE("Notice deadline"),
    ACTION("Recommended action date"), UNKNOWN("Unlabeled date")
}
internal enum class DateFormat { ISO, DMY, MDY, WORD_MONTH }

internal data class DocumentTemplate(
    val id: String,
    val category: String,
    val keywords: List<String>,
    val formats: Set<DateFormat> = DateFormat.entries.toSet(),
    val reminders: Set<Int> = emptySet(),
    val jurisdiction: String = "",
    val version: Int = 1,
    val sources: List<String> = emptyList(),
    val renewalPortal: String? = null,
    val renewalInstructions: String? = null,
    val checks: Set<String> = setOf("order_validity_dates"),
    val labels: Map<DateField, List<String>> = emptyMap()
)

internal data class DateCandidate(
    val field: DateField,
    val date: LocalDate,
    val page: Int,
    val score: Int,
    val sourceLabel: String?,
    val printedValue: String,
    val ambiguousFormat: DateFormat? = null,
    val region: ScanRegion? = null,
    val fromPdfTextLayer: Boolean = false
)

internal data class DocumentRecognition(
    val template: DocumentTemplate,
    val candidates: List<DateCandidate>,
    val explicitNoExpiry: Boolean,
    val dateOrderWarning: Boolean
) {
    val expiryOptions: List<DateCandidate>
        get() = candidates.filter { it.field == DateField.EXPIRY }.distinctBy { it.date }
}
