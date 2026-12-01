package com.talha.ruz.tasks

import com.talha.ruz.gantt.DragHandle
import com.talha.ruz.gantt.Span
import com.talha.ruz.recur.Freq
import com.talha.ruz.recur.Recurrence
import com.talha.ruz.remind.ReminderDefaults
import com.talha.ruz.remind.nextReminderAt
import com.talha.ruz.remind.reminderTriggerAt
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaskDatesTest {
    private val tz = TimeZone.UTC
    private fun ms(d: Int, h: Int = 0, m: Int = 0, month: Int = 12) =
        LocalDateTime(2026, month, d, h, m).toInstant(tz).toEpochMilliseconds()

    @Test fun startAndDueMakeABar() {
        val g = TaskDates(ms(2, 9), true, ms(5), false).ganttSpan(tz)!!
        assertFalse(g.milestone)
        assertEquals(ms(2, 9), g.span.startMs)
        assertEquals(ms(6), g.span.endMs) // saatsiz son tarih o günün sonu
    }

    @Test fun dateOnlyStartIsOneDay() {
        val g = TaskDates(ms(3), false).ganttSpan(tz)!!
        assertTrue(g.allDay)
        assertEquals(Span(ms(3), 1440), g.span)
    }

    @Test fun timedStartIsOneHour() {
        assertEquals(Span(ms(3, 14), 60), TaskDates(ms(3, 14), true).ganttSpan(tz)!!.span)
    }

    @Test fun dueOnlyIsMilestone() {
        val g = TaskDates(dueAt = ms(10)).ganttSpan(tz)!!
        assertTrue(g.milestone)
        assertEquals(ms(10), g.span.startMs)
        assertNull(TaskDates().ganttSpan(tz))
    }

    @Test fun dueBeforeStartFallsBackToMinimum() {
        val g = TaskDates(ms(5, 10), true, ms(5, 9), true).ganttSpan(tz)!!
        assertEquals(Span(ms(5, 10), 60), g.span)
    }

    @Test fun movingShiftsBothDates() {
        val d = TaskDates(ms(2), false, ms(4), false)
        val g = d.ganttSpan(tz)!!.span
        val moved = d.withSpan(Span(g.startMs + 86_400_000L, g.durationMin), DragHandle.Move, tz)
        assertEquals(TaskDates(ms(3), false, ms(5), false), moved)
    }

    @Test fun stretchingStartOnlyCreatesDue() {
        val d = TaskDates(ms(2, 9), true)
        val r = d.withSpan(Span(ms(2, 9), 180), DragHandle.End, tz)
        assertEquals(TaskDates(ms(2, 9), true, ms(2, 12), true), r)
        // Yalnız taşımak son tarih eklemez.
        assertEquals(TaskDates(ms(2, 11), true), d.withSpan(Span(ms(2, 11), 60), DragHandle.Move, tz))
    }

    @Test fun movingMilestoneMovesDue() {
        val d = TaskDates(dueAt = ms(10))
        assertEquals(TaskDates(dueAt = ms(12)), d.withSpan(Span(ms(12, 5), 1440), DragHandle.Move, tz))
    }

    @Test fun stretchingMilestoneStartMakesABar() {
        val d = TaskDates(dueAt = ms(10))
        val r = d.withSpan(Span(ms(7), 4 * 1440), DragHandle.Start, tz)
        assertEquals(TaskDates(ms(7), false, ms(10), false), r)
        assertEquals(Span(ms(7), 4 * 1440), r.ganttSpan(tz)!!.span)
    }

    @Test fun nextMonthlyOccurrence() {
        val rule = Recurrence(Freq.Monthly, monthDay = 15)
        val d = TaskDates(dueAt = ms(15, month = 11))
        assertEquals(TaskDates(dueAt = ms(15, month = 12)), d.nextOccurrence(rule, tz))
        val future = d.futureOccurrences(rule, ms(20, month = 12) + 40L * 86_400_000L, tz)
        assertEquals(2, future.size) // 15 Ara, 15 Oca
    }

    @Test fun nextWeeklyKeepsTime() {
        val rule = Recurrence(Freq.Weekly, weekdays = setOf(1)) // pazartesi
        val d = TaskDates(ms(7, 10), true, ms(7, 11), true) // 7 Ara 2026 pazartesi
        assertEquals(TaskDates(ms(14, 10), true, ms(14, 11), true), d.nextOccurrence(rule, tz))
    }

    @Test fun reminderTimes() {
        val start = ms(2, 14)
        val min = 60_000L
        assertEquals(start - 15 * min, reminderTriggerAt(start, false, null, tz))
        assertEquals(start, reminderTriggerAt(start, false, 0, tz))
        assertNull(reminderTriggerAt(start, false, ReminderDefaults.OFF, tz))
        assertEquals(ms(2, 9), reminderTriggerAt(ms(2), true, null, tz))
    }

    @Test fun dailyRemindersUntilDone() {
        val fiveDays = TaskDates(ms(2), false, ms(6), false)
        // İlk gün sabah 09:00, sonra her sabah 09:00.
        assertEquals(ms(2, 9), nextReminderAt(fiveDays, null, ms(1, 20), tz))
        assertEquals(ms(3, 9), nextReminderAt(fiveDays, null, ms(2, 9), tz))
        assertEquals(ms(4, 9), nextReminderAt(fiveDays, null, ms(3, 10), tz))
        assertEquals(ms(6, 9), nextReminderAt(fiveDays, null, ms(6, 8), tz))
        // Son tarih geçti, tamamlanmadı: her sabah devam eder.
        assertEquals(ms(8, 9), nextReminderAt(fiveDays, null, ms(7, 12), tz))
        // Saatli iş: ilk gün 15 dk önce, ertesi gün 09:00.
        val timed = TaskDates(ms(2, 14), true)
        assertEquals(ms(2, 14) - 15 * 60_000L, nextReminderAt(timed, null, ms(2, 8), tz))
        assertEquals(ms(3, 9), nextReminderAt(timed, null, ms(2, 14), tz))
        // Kapalı hatırlatma ve tarihsiz görev.
        assertNull(nextReminderAt(fiveDays, ReminderDefaults.OFF, ms(1), tz))
        assertNull(nextReminderAt(TaskDates(), null, ms(1), tz))
    }
}
