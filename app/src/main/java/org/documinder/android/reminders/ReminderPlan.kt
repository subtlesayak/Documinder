package org.documinder.android.reminders

import org.documinder.android.data.Document
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

internal data class Occurrence(
    val key: String,
    val time: Instant,
    val keys: Set<String> = setOf(key)
)

internal object ReminderPlan {
    private val deliveryWindow = Duration.ofDays(1)

    fun forDocument(document: Document, zone: ZoneId): List<Occurrence> {
        if (document.archived || document.needsVerification) return emptyList()
        return occurrences(document, zone)
    }

    fun retainedKeys(document: Document, zone: ZoneId): Set<String> =
        occurrences(document, zone).flatMapTo(mutableSetOf()) { it.keys }

    private fun occurrences(document: Document, zone: ZoneId): List<Occurrence> {
        return buildList {
            document.expiry?.let { expiry ->
                document.reminderOffsets.sortedDescending().forEach { offset ->
                    add(Occurrence(key("${document.scheduleToken}:$offset"),
                        expiry.minusDays(offset.toLong()).atTime(document.reminderTime).atZone(zone).toInstant()))
                }
            }
            document.customReminders.sorted().forEach { custom ->
                add(Occurrence(key("${document.scheduleToken}:custom:$custom"), custom.atZone(zone).toInstant()))
            }
        }.groupBy(Occurrence::time).values.map { group ->
            group.first().copy(keys = group.flatMapTo(mutableSetOf()) { it.keys })
        }
    }

    fun snoozed(original: String, time: Instant): Occurrence = Occurrence(key("$original:snooze:$time"), time)

    private fun key(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.encodeToByteArray()).joinToString("") { "%02x".format(it) }

    fun due(occurrences: List<Occurrence>, delivered: Set<String>, now: Instant): List<Occurrence> =
        occurrences.filter { occurrence ->
            occurrence.keys.none(delivered::contains) && occurrence.time <= now && occurrence.time > now.minus(deliveryWindow)
        }

    fun next(occurrences: List<Occurrence>, now: Instant): Instant? =
        occurrences.asSequence().map { it.time }.filter { it > now }.minOrNull()
}
