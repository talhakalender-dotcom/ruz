package com.talha.ruz.agenda

import com.talha.ruz.tasks.TaskDates
import com.talha.ruz.tasks.nextDayStart
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Gündemdeki (saat, widget) bir görev: yalnızca gösterim için gerekenler. */
data class AgendaTask(val id: String, val title: String, val dates: TaskDates)

/** Gösterilecek satır ve sağındaki kısa etiket ("14:00", "gecikti", "yarın · başlıyor"). */
data class AgendaEntry(val task: AgendaTask, val label: String)

/** Geciken, bugünkü ve yakındaki (gün sınırı yok) açık görevler. */
data class Agenda(val overdue: List<AgendaEntry>, val today: List<AgendaEntry>, val upcoming: List<AgendaEntry>) {
    /** Bugün yapılması gereken: geciken + bugünkü. */
    val todayCount: Int get() = overdue.size + today.size
    val isEmpty: Boolean get() = overdue.isEmpty() && today.isEmpty() && upcoming.isEmpty()
}

/** Son tarihi geçti mi? Saatsiz son tarih o günün sonuna kadar geçerli. */
fun TaskDates.isOverdueAt(now: Long, timeZone: TimeZone): Boolean {
    val at = dueAt ?: return false
    val end = if (dueHasTime) at else nextDayStart(at, timeZone)
    return end <= now
}

private fun hhmm(ms: Long, timeZone: TimeZone): String {
    val t = Instant.fromEpochMilliseconds(ms).toLocalDateTime(timeZone).time
    return t.hour.toString().padStart(2, '0') + ":" + t.minute.toString().padStart(2, '0')
}

/**
 * Açık görevlerden gündem. [tasks] tamamlanmamış görevler olmalı.
 * - Geciken: son tarihi geçmiş.
 * - Bugün: başlangıcı ya da son tarihi bugün.
 * - Yakında: bugünden sonraki ilk olayına (başlangıç ya da son tarih) göre, en yakından.
 */
fun buildAgenda(tasks: List<AgendaTask>, now: Long, timeZone: TimeZone): Agenda {
    fun dateOf(ms: Long): LocalDate = Instant.fromEpochMilliseconds(ms).toLocalDateTime(timeZone).date
    val today = dateOf(now)
    val dated = tasks.filter { !it.dates.isEmpty }
    val overdue = dated.filter { it.dates.isOverdueAt(now, timeZone) }.sortedBy { it.dates.dueAt }
    val overdueIds = overdue.map { it.id }.toSet()
    val todays = dated
        .filter { it.id !in overdueIds }
        .filter { t -> t.dates.startAt?.let { dateOf(it) } == today || t.dates.dueAt?.let { dateOf(it) } == today }
        .sortedWith(compareBy({ !it.dates.firstHasTime }, { it.dates.firstAt }))
    val shown = overdueIds + todays.map { it.id }
    val upcoming = dated.filter { it.id !in shown }.mapNotNull { t ->
        val events = listOfNotNull(
            t.dates.startAt?.let { Triple(it, false, dateOf(it)) },
            t.dates.dueAt?.let { Triple(it, true, dateOf(it)) },
        ).filter { it.third > today }.sortedBy { it.first }
        events.firstOrNull()?.let { (at, isDue, day) ->
            val days = today.daysUntil(day)
            val d = if (days == 1) "yarın" else "$days gün"
            at to AgendaEntry(t, "$d · " + if (isDue) "son tarih" else "başlıyor")
        }
    }.sortedBy { it.first }.map { it.second }
    return Agenda(
        overdue = overdue.map { AgendaEntry(it, "gecikti") },
        today = todays.map { t ->
            val label = t.dates.startAt?.takeIf { t.dates.startHasTime }?.let { hhmm(it, timeZone) }
                ?: t.dates.dueAt?.takeIf { t.dates.dueHasTime }?.let { "son " + hhmm(it, timeZone) }
                ?: ""
            AgendaEntry(t, label)
        },
        upcoming = upcoming,
    )
}
