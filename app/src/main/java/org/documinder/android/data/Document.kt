package org.documinder.android.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

enum class Validity(val label: String) {
    VALID("Valid"), SOON("Expiring soon"), EXPIRED("Expired"), NO_EXPIRY("No expiry"), UNVERIFIED("Needs verification")
}

data class RenewalVersion(
    val title: String,
    val category: String,
    val expiry: LocalDate?,
    val notes: String,
    val renewedOn: LocalDate,
    val fields: Map<String, String> = emptyMap(),
    val tags: Set<String> = emptySet(),
    val profileId: String? = null,
    val reminderOffsets: Set<Int> = emptySet(),
    val reminderTime: LocalTime? = null,
    val customReminders: Set<LocalDateTime> = emptySet(),
    val recurrenceMonths: Int? = null,
    val renewalInstructions: String = "",
    val renewalPortal: String? = null,
    val needsVerification: Boolean = false
)

data class Document(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val category: String = "Other",
    val expiry: LocalDate? = null,
    val notes: String = "",
    val archived: Boolean = false,
    val reminderOffsets: Set<Int> = emptySet(),
    val reminderTime: LocalTime = LocalTime.of(9, 0),
    val scheduleToken: String = UUID.randomUUID().toString(),
    val editedAt: Long = System.currentTimeMillis(),
    val profileId: String? = null,
    val tags: Set<String> = emptySet(),
    val renewalInstructions: String = "",
    val renewalPortal: String? = null,
    val recurrenceMonths: Int? = null,
    val customReminders: Set<LocalDateTime> = emptySet(),
    val fields: Map<String, String> = emptyMap(),
    val history: List<RenewalVersion> = emptyList(),
    val needsVerification: Boolean = false
) {
    fun validity(today: LocalDate): Validity = when {
        needsVerification -> Validity.UNVERIFIED
        expiry == null -> Validity.NO_EXPIRY
        expiry < today -> Validity.EXPIRED
        expiry <= today.plusDays(30) -> Validity.SOON
        else -> Validity.VALID
    }

    fun renew(newExpiry: LocalDate, today: LocalDate): Document {
        require(newExpiry >= today && newExpiry != expiry)
        return copy(
            expiry = newExpiry,
            scheduleToken = UUID.randomUUID().toString(),
            history = history + RenewalVersion(
                title, category, expiry, notes, today,
                fields = fields.toMap(),
                tags = tags.toSet(),
                profileId = profileId,
                reminderOffsets = reminderOffsets.toSet(),
                reminderTime = reminderTime,
                customReminders = customReminders.toSet(),
                recurrenceMonths = recurrenceMonths,
                renewalInstructions = renewalInstructions,
                renewalPortal = renewalPortal,
                needsVerification = needsVerification
            ),
            customReminders = customReminders.filter { it.toLocalDate() >= today }.toSet(),
            needsVerification = false,
            editedAt = System.currentTimeMillis()
        )
    }

    companion object {
        val presets = linkedMapOf(
            "Passport" to setOf(365, 180, 90, 30),
            "Driving licence" to setOf(180, 90, 30, 7),
            "Insurance" to setOf(60, 30, 7, 1),
            "PUC certificate" to setOf(30, 15, 7, 1),
            "Other" to setOf(90, 30, 7, 1)
        )
    }
}
