package com.talha.ruz.agenda

import com.talha.ruz.tasks.TaskDates
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals

class AgendaTest {
    private val tz = TimeZone.UTC
    private fun ms(d: Int, h: Int = 0, m: Int = 0) = LocalDateTime(2026, 12, d, h, m).toInstant(tz).toEpochMilliseconds()
    private fun t(id: String, dates: TaskDates) = AgendaTask(id, id, dates)

    @Test fun sortsIntoSections() {
        val now = ms(10, 12)
        val a = buildAgenda(
            listOf(
                t("late", TaskDates(dueAt = ms(9))),
                t("todayTimed", TaskDates(ms(10, 14), true)),
                t("todayDue", TaskDates(dueAt = ms(10))), // saatsiz son tarih gün sonuna kadar gecikmiş sayılmaz
                t("in3", TaskDates(dueAt = ms(13))),
                t("tomorrow", TaskDates(ms(11), false)),
                t("none", TaskDates()),
            ),
            now,
            tz,
        )
        assertEquals(listOf("late"), a.overdue.map { it.task.id })
        assertEquals(listOf("todayTimed", "todayDue"), a.today.map { it.task.id })
        assertEquals("14:00", a.today.first().label)
        assertEquals(listOf("tomorrow", "in3"), a.upcoming.map { it.task.id })
        assertEquals(listOf("yarın · başlıyor", "3 gün · son tarih"), a.upcoming.map { it.label })
        assertEquals(3, a.todayCount)
    }

    @Test fun payloadRoundTrip() {
        val tasks = listOf(
            t("a", TaskDates(ms(2, 9), true, ms(4), false)),
            t("b", TaskDates(dueAt = ms(5, 17), dueHasTime = true)),
        )
        assertEquals(tasks, AgendaPayload.of(tasks).tasks())
    }
}
