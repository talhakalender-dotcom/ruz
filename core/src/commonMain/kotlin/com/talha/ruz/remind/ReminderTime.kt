package com.talha.ruz.remind

import com.talha.ruz.gantt.localDayStart
import com.talha.ruz.tasks.TaskDates
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Hatırlatma ayarları. İşteki değer null ise varsayılan kullanılır. */
object ReminderDefaults {
    /** Saati olan işler: başlangıçtan kaç dakika önce. */
    const val MINUTES_BEFORE = 15

    /** Bu değer "hatırlatma kapalı" demektir. */
    const val OFF = -1

    /** Tam gün işler ve son tarihler o sabah bu saatte hatırlatır. */
    const val ALL_DAY_HOUR = 9
}

/**
 * Hatırlatmanın çalacağı an (epoch ms); kapalıysa null.
 * Saati olan iş: başlangıçtan [reminderMinBefore] (yoksa 15) dakika önce. Tam gün iş: o sabah 09:00.
 */
fun reminderTriggerAt(startAt: Long, allDay: Boolean, reminderMinBefore: Int?, timeZone: TimeZone): Long? {
    if (reminderMinBefore == ReminderDefaults.OFF) return null
    return if (allDay) {
        localDayStart(startAt, timeZone) + ReminderDefaults.ALL_DAY_HOUR * 3_600_000L
    } else {
        startAt - (reminderMinBefore ?: ReminderDefaults.MINUTES_BEFORE) * 60_000L
    }
}

/**
 * Görevin bir sonraki hatırlatma anı ([now]'dan sonra); hatırlatma kapalıysa ya da tarih yoksa null.
 * - İlk gün: [reminderTriggerAt] (saatliyse başlangıçtan önce, saatsizse 09:00).
 * - Sonraki her gün 09:00: çok günlük işte son tarihe kadar, gecikirse tamamlanana kadar.
 *   (Tamamlanan görevler zaten planlanmaz; "Yarına at" tarihleri ileri aldığı için zinciri de ileri alır.)
 */
fun nextReminderAt(dates: TaskDates, reminderMinBefore: Int?, now: Long, timeZone: TimeZone): Long? {
    if (reminderMinBefore == ReminderDefaults.OFF) return null
    val firstAt = dates.firstAt ?: return null
    val first = reminderTriggerAt(firstAt, !dates.firstHasTime, reminderMinBefore, timeZone)
    if (first != null && first > now) return first
    val firstDay = Instant.fromEpochMilliseconds(firstAt).toLocalDateTime(timeZone).date
    val nowDay = Instant.fromEpochMilliseconds(now).toLocalDateTime(timeZone).date
    fun nineOn(d: LocalDate) = LocalDateTime(d, LocalTime(ReminderDefaults.ALL_DAY_HOUR, 0)).toInstant(timeZone).toEpochMilliseconds()
    var day = maxOf(firstDay.plus(1, DateTimeUnit.DAY), nowDay)
    if (nineOn(day) <= now) day = day.plus(1, DateTimeUnit.DAY)
    return nineOn(day)
}
