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

    @Test fun pastStartOnlyTaskIsOverdueNotLost() {
        val now = ms(10, 12)
        val a = buildAgenda(
            listOf(
                t("startedTwoDaysAgo", TaskDates(ms(8), false)),
                t("lateToday", TaskDates(dueAt = ms(10, 9), dueHasTime = true)),
                t("thisMorning", TaskDates(ms(10, 9), true)), // saatli başlangıç gün bitene kadar bugündür
            ),
            now,
            tz,
        )
        assertEquals(listOf("startedTwoDaysAgo", "lateToday"), a.overdue.map { it.task.id })
        assertEquals(listOf("2 gün gecikti", "gecikti"), a.overdue.map { it.label })
        assertEquals(listOf("thisMorning"), a.today.map { it.task.id })
    }

    @Test fun payloadRoundTrip() {
        val tasks = listOf(
            t("a", TaskDates(ms(2, 9), true, ms(4), false)),
            t("b", TaskDates(dueAt = ms(5, 17), dueHasTime = true)),
        )
        assertEquals(tasks, AgendaPayload.of(tasks).tasks())
    }
}
