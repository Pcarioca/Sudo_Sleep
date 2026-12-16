package com.example.sudosleep

import java.time.LocalDate
import java.time.LocalDateTime
import com.example.sudosleep.data.local.entity.AcademicEventEntity
import com.example.sudosleep.data.local.entity.TimetableEntryEntity
import com.example.sudosleep.data.repository.SudoSleepRepository
import com.example.sudosleep.notifications.NotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleUpgradesTest {

    @Test
    fun testCanceledThisWeekOnlyAffectsTargetWeek() {
        val currentWeekMonday = LocalDate.of(2026, 11, 16)
        val nextWeekMonday = currentWeekMonday.plusWeeks(1)
        val targetWeekEpochId = SudoSleepRepository.computeWeekEpochId(currentWeekMonday)

        val entry = TimetableEntryEntity(
            id = 1L,
            subjectId = 1L,
            requirementId = 1L,
            day = 1,
            startHour = 8,
            duration = 2,
            canceledWeekEpochId = targetWeekEpochId
        )

        assertTrue(
            "Entry must be marked canceled during the target week",
            SudoSleepRepository.isCanceledForWeek(entry, currentWeekMonday.plusDays(2))
        )
        assertFalse(
            "Entry must automatically resume in the following week",
            SudoSleepRepository.isCanceledForWeek(entry, nextWeekMonday)
        )
    }

    @Test
    fun testMultipleReminderOffsetsParsing() {
        val entry = TimetableEntryEntity(
            id = 2L,
            subjectId = 1L,
            requirementId = 1L,
            day = 3,
            startHour = 10,
            duration = 2,
            reminderOffsetsCsv = "60, 15, 1440, 15"
        )
        assertEquals(listOf(15, 60, 1440), entry.getReminderOffsetsMinutes())

        val exam = AcademicEventEntity(
            id = 5L,
            title = "Final Exam",
            eventType = "Exam",
            dateEpochDay = LocalDate.of(2026, 12, 1).toEpochDay(),
            reminderOffsetsCsv = "30,1440"
        )
        assertEquals(listOf(30, 1440), exam.getReminderOffsetsMinutes())
        assertEquals("1 day before", NotificationHelper.formatOffsetLabel(1440))
        assertEquals("1h before", NotificationHelper.formatOffsetLabel(60))
        assertEquals("15m before", NotificationHelper.formatOffsetLabel(15))
    }

    @Test
    fun testRequestCodesAreCollisionFreeAcrossEntriesEventsAndLargeOffsets() {
        val seenCodes = mutableSetOf<Int>()
        val offsets = listOf(5, 10, 15, 30, 60, 120, 1440, 2880)
        for (id in 1L..200L) {
            for (offset in offsets) {
                val entryCode = NotificationHelper.buildEntryRequestCode(id, offset)
                val eventCode = NotificationHelper.buildEventRequestCode(id, offset)
                assertTrue("Entry requestCode must be positive", entryCode > 0)
                assertTrue("Event requestCode must be positive", eventCode > 0)
                assertTrue("Duplicate entry requestCode detected for id=$id offset=$offset", seenCodes.add(entryCode))
                assertTrue("Duplicate event requestCode detected for id=$id offset=$offset", seenCodes.add(eventCode))
            }
        }
    }

    @Test
    fun testPerOffsetTriggerRollsMissedWindowToNextWeekWhileKeepingImminentOffsetToday() {
        // Wednesday Dec 16, 2026 at 09:50; class starts at 10:00
        val now = LocalDateTime.of(2026, 12, 16, 9, 50, 0)
        val entry = TimetableEntryEntity(
            id = 4L,
            subjectId = 2L,
            requirementId = 2L,
            day = 3, // Wednesday
            startHour = 10,
            duration = 2,
            reminderOffsetsCsv = "5,15,60,1440"
        )

        // 5m before (09:55 today) is still in the future -> fires TODAY
        val fiveMin = NotificationHelper.computeNextClassReminderTrigger(entry, 5, now)
        assertNotNull(fiveMin)
        assertEquals(LocalDate.of(2026, 12, 16), fiveMin!!.first)
        assertEquals(LocalDateTime.of(2026, 12, 16, 9, 55, 0), fiveMin.second)

        // 15m before (09:45 today already passed) -> rolls to NEXT Wednesday (Dec 23 09:45)
        val fifteenMin = NotificationHelper.computeNextClassReminderTrigger(entry, 15, now)
        assertNotNull(fifteenMin)
        assertEquals(LocalDate.of(2026, 12, 23), fifteenMin!!.first)
        assertEquals(LocalDateTime.of(2026, 12, 23, 9, 45, 0), fifteenMin.second)

        // 1 day before (Dec 15 10:00 already passed) -> rolls to Tuesday Dec 22 10:00
        val oneDay = NotificationHelper.computeNextClassReminderTrigger(entry, 1440, now)
        assertNotNull(oneDay)
        assertEquals(LocalDate.of(2026, 12, 23), oneDay!!.first)
        assertEquals(LocalDateTime.of(2026, 12, 22, 10, 0, 0), oneDay.second)
    }

    @Test
    fun testTriggerSkipsMultipleConsecutiveCanceledWeeks() {
        // Monday Dec 14, 2026 at 08:00; class at Monday 10:00
        val now = LocalDateTime.of(2026, 12, 14, 8, 0, 0)
        val week1 = SudoSleepRepository.computeWeekEpochId(LocalDate.of(2026, 12, 14))
        val week2 = SudoSleepRepository.computeWeekEpochId(LocalDate.of(2026, 12, 21))
        val entry = TimetableEntryEntity(
            id = 7L,
            subjectId = 1L,
            requirementId = 1L,
            day = 1, // Monday
            startHour = 10,
            duration = 2,
            canceledIsoWeeksCsv = "$week1,$week2"
        )

        val result = NotificationHelper.computeNextClassReminderTrigger(entry, 15, now)
        assertNotNull(result)
        // Must skip Dec 14 and Dec 21 and land on Dec 28 at 09:45
        assertEquals(LocalDate.of(2026, 12, 28), result!!.first)
        assertEquals(LocalDateTime.of(2026, 12, 28, 9, 45, 0), result.second)
    }

    @Test
    fun testEventReminderTriggerRespectsFutureAndPastOffsets() {
        val now = LocalDateTime.of(2026, 12, 16, 21, 50, 0)
        val exam = AcademicEventEntity(
            id = 10L,
            title = "Algorithms Exam",
            eventType = "Exam",
            dateEpochDay = LocalDate.of(2026, 12, 16).toEpochDay(),
            startHour = 22,
            duration = 2,
            reminderOffsetsCsv = "5,15,60"
        )

        // 5m before (21:55) is in the future -> scheduled
        assertEquals(
            LocalDateTime.of(2026, 12, 16, 21, 55, 0),
            NotificationHelper.computeEventReminderTrigger(exam, 5, now)
        )
        // 15m before (21:45) already passed -> skipped
        assertNull(NotificationHelper.computeEventReminderTrigger(exam, 15, now))
    }
}
