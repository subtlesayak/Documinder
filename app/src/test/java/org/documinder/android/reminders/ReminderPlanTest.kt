package org.documinder.android.reminders

import org.documinder.android.data.Document
import org.documinder.android.data.Validity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderPlanTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val document = Document(
        title = "Synthetic policy",
        expiry = LocalDate.of(2028, 2, 29),
        reminderOffsets = setOf(0, 1, 30),
        reminderTime = LocalTime.of(9, 0)
    )

    @Test fun computesLocalOffsetsAcrossLeapDay() {
        assertEquals(
            listOf("2028-01-30T03:30:00Z", "2028-02-28T03:30:00Z", "2028-02-29T03:30:00Z").map(Instant::parse),
            ReminderPlan.forDocument(document, zone).map { it.time }
        )
    }

    @Test fun ignoresArchivedAndUndatedDocuments() {
        assertTrue(ReminderPlan.forDocument(document.copy(archived = true), zone).isEmpty())
        assertTrue(ReminderPlan.forDocument(document.copy(expiry = null), zone).isEmpty())
    }

    @Test fun overdueWindowAndDeliveryDeduplication() {
        val plan = ReminderPlan.forDocument(document, zone)
        val now = Instant.parse("2028-02-28T06:00:00Z")
        assertEquals(listOf(plan[1]), ReminderPlan.due(plan, emptySet(), now))
        assertTrue(ReminderPlan.due(plan, setOf(plan[1].key), now).isEmpty())
        assertEquals(plan[2].time, ReminderPlan.next(plan, now))
    }

    @Test fun reschedulingUsesLocalTimeAndTheSameDeliveryKey() {
        val original = ReminderPlan.forDocument(document, zone).first()
        val moved = ReminderPlan.forDocument(document, ZoneId.of("Pacific/Auckland")).first()
        assertEquals(original.key, moved.key)
        assertNotEquals(original.time, moved.time)
    }

    @Test fun validityCountsExpiryDayAsCurrent() {
        assertEquals(Validity.SOON, document.validity(LocalDate.of(2028, 2, 29)))
        assertEquals(Validity.EXPIRED, document.validity(LocalDate.of(2028, 3, 1)))
        assertEquals(Validity.NO_EXPIRY, document.copy(expiry = null).validity(LocalDate.of(2028, 2, 29)))
    }

    @Test fun renewalPreservesHistoryAndGivesNewRemindersUniqueKeys() {
        val old = document.copy(reminderOffsets = setOf(0, -3), recurrenceMonths = 12)
        val renewed = old.renew(LocalDate.of(2029, 2, 28), LocalDate.of(2028, 2, 20))
        assertEquals(old.expiry, renewed.history.single().expiry)
        assertEquals("2029-03-03T03:30:00Z", ReminderPlan.forDocument(renewed, zone)[1].time.toString())
        assertTrue(ReminderPlan.forDocument(old, zone).map { it.key }.toSet()
            .intersect(ReminderPlan.forDocument(renewed, zone).map { it.key }.toSet()).isEmpty())
    }

    @Test fun customRemindersCanBeUsedWithoutExpiryAndVerificationPausesScheduling() {
        val custom = document.copy(expiry = null, customReminders = setOf(LocalDateTime.of(2030, 9, 1, 8, 0)))
        assertEquals(Instant.parse("2030-09-01T02:30:00Z"), ReminderPlan.forDocument(custom, zone).single().time)
        assertTrue(ReminderPlan.forDocument(custom.copy(needsVerification = true), zone).isEmpty())
    }

    @Test fun aPresetAndCustomReminderAtTheSameTimeShareOneDelivery() {
        val custom = document.expiry!!.atTime(document.reminderTime)
        val preset = document.copy(reminderOffsets = setOf(0))
        val oldCustomKey = ReminderPlan.forDocument(
            preset.copy(reminderOffsets = emptySet(), customReminders = setOf(custom)), zone
        ).single().key
        val occurrence = ReminderPlan.forDocument(preset.copy(customReminders = setOf(custom)), zone).single()

        assertEquals(setOf(ReminderPlan.forDocument(preset, zone).single().key, oldCustomKey), occurrence.keys)
        assertEquals(listOf(occurrence), ReminderPlan.due(listOf(occurrence), emptySet(), occurrence.time))
        assertTrue(ReminderPlan.due(listOf(occurrence), setOf(oldCustomKey), occurrence.time).isEmpty())
    }

    @Test fun localTimesThatCoalesceInADaylightSavingGapShareOneDelivery() {
        val planned = ReminderPlan.forDocument(document.copy(expiry = null, customReminders = setOf(
            LocalDateTime.of(2029, 3, 11, 2, 30), LocalDateTime.of(2029, 3, 11, 3, 30)
        )), ZoneId.of("America/New_York"))

        assertEquals(2, planned.single().keys.size)
        assertEquals(Instant.parse("2029-03-11T07:30:00Z"), planned.single().time)
    }

    @Test fun archivingPausesDeliveryWithoutDiscardingTheCurrentSchedulesHistory() {
        val before = ReminderPlan.forDocument(document, zone).flatMap { it.keys }.toSet()
        val paused = document.copy(archived = true)
        assertTrue(ReminderPlan.forDocument(paused, zone).isEmpty())
        assertEquals(before, ReminderPlan.retainedKeys(paused, zone))
    }
}
