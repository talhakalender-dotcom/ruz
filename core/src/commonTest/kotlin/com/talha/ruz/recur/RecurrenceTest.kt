package com.talha.ruz.recur

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RecurrenceTest {
    private fun d(m: Int, day: Int, y: Int = 2026) = LocalDate(y, m, day)

    @Test fun nextAfter() {
        assertEquals(d(12, 15), Recurrence(Freq.Monthly, monthDay = 15).nextAfter(d(11, 15), d(11, 15)))
        assertEquals(d(11, 30), Recurrence(Freq.Weekly, weekdays = setOf(1, 4)).nextAfter(d(11, 26), d(11, 26)))
        assertEquals(d(11, 26), Recurrence(Freq.Daily).nextAfter(d(11, 25), d(11, 25)))
    }

    @Test fun labels() {
        assertEquals("Her ayın 15'i", Recurrence(Freq.Monthly, monthDay = 15).label())
        assertEquals("Her ayın 1'i", Recurrence(Freq.Monthly, monthDay = 1).label())
        assertEquals("Her ayın 20'si", Recurrence(Freq.Monthly, monthDay = 20).label())
        assertEquals("Her ayın son günü", Recurrence(Freq.Monthly, monthDay = -1).label())
        assertEquals("Her pazartesi, perşembe", Recurrence(Freq.Weekly, weekdays = setOf(1, 4)).label())
        assertEquals("2 haftada bir cuma", Recurrence(Freq.Weekly, interval = 2, weekdays = setOf(5)).label())
        assertEquals("Hafta içi her gün", Recurrence(Freq.Weekly, weekdays = setOf(1, 2, 3, 4, 5)).label())
        assertEquals("Her gün", Recurrence(Freq.Daily).label())
        assertEquals("Her yıl 15 aralık", Recurrence(Freq.Yearly, monthDay = 15, month = 12).label())
    }

    @Test fun encodeDecode() {
        listOf(
            Recurrence(Freq.Monthly, monthDay = 15),
            Recurrence(Freq.Weekly, interval = 2, weekdays = setOf(1, 4)),
            Recurrence(Freq.Yearly, monthDay = 29, month = 2),
            Recurrence(Freq.Daily, interval = 3),
        ).forEach { assertEquals(it, Recurrence.decode(it.encode())) }
        assertNull(Recurrence.decode(""))
    }

    @Test fun occurrences() {
        assertEquals(
            listOf(d(1, 31, 2027), d(2, 28, 2027), d(3, 31, 2027)),
            Recurrence(Freq.Monthly, monthDay = 31).occurrences(d(1, 31, 2027), d(1, 1, 2027), d(3, 31, 2027)),
        )
        assertEquals(
            listOf(d(11, 27), d(12, 11), d(12, 25)),
            Recurrence(Freq.Weekly, interval = 2, weekdays = setOf(5)).occurrences(d(11, 27), d(11, 25), d(12, 31)),
        )
        assertEquals(
            listOf(d(11, 26), d(11, 27), d(11, 28)),
            Recurrence(Freq.Daily).occurrences(d(11, 26), d(11, 20), d(11, 28)),
        )
    }
}
