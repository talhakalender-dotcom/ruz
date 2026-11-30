package com.talha.ruz.tasks

import com.talha.ruz.gantt.DragHandle
import com.talha.ruz.gantt.Span
import com.talha.ruz.gantt.localDayStart
import com.talha.ruz.recur.Recurrence
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

private const val DAY_MS = 86_400_000L

/**
 * Bir görevin tarihleri. Saatsiz tarihler o günün yerel gece yarısı olarak saklanır.
 * [startAt]: "Tarih/saat" (Gantt çubuğunun başı). [dueAt]: "Son tarih" (çubuğun sonu).
 */
data class TaskDates(
    val startAt: Long? = null,
    val startHasTime: Boolean = false,
    val dueAt: Long? = null,
    val dueHasTime: Boolean = false,
) {
    val isEmpty: Boolean get() = startAt == null && dueAt == null

    /** Sıralama ve hatırlatma için ilk tarih: başlangıç, yoksa son tarih. */
    val firstAt: Long? get() = startAt ?: dueAt

    /** İlk tarihin saati var mı? */
    val firstHasTime: Boolean get() = if (startAt != null) startHasTime else dueHasTime
}

/** Gantt'ta çizilecek zaman: çubuk ya da ◆ kilometre taşı. */
data class GanttSpan(val span: Span, val milestone: Boolean, val allDay: Boolean)

/** Ertesi günün yerel gece yarısı. */
fun nextDayStart(ms: Long, timeZone: TimeZone): Long =
    localDayStart(localDayStart(ms, timeZone) + DAY_MS + 3_600_000L, timeZone)

/**
 * Tarihlerin Gantt karşılığı.
 * - Başlangıç + son tarih: başlangıçtan son tarihe çubuk (saatsiz son tarih o günün sonu).
 * - Yalnız başlangıç: saatliyse 1 saat, saatsizse o gün.
 * - Yalnız son tarih: ◆.
 */
fun TaskDates.ganttSpan(timeZone: TimeZone): GanttSpan? {
    val s = startAt
    val d = dueAt
    if (s == null && d == null) return null
    if (s == null) {
        val at = if (dueHasTime) d!! else localDayStart(d!!, timeZone)
        val dur = if (dueHasTime) 0 else ((nextDayStart(at, timeZone) - at) / 60_000L).toInt()
        return GanttSpan(Span(at, dur), milestone = true, allDay = !dueHasTime)
    }
    val start = if (startHasTime) s else localDayStart(s, timeZone)
    val minEnd = if (startHasTime) start + 3_600_000L else nextDayStart(start, timeZone)
    val end = when {
        d == null -> minEnd
        dueHasTime -> d
        else -> nextDayStart(d, timeZone)
    }.let { if (it <= start) minEnd else it }
    return GanttSpan(Span(start, ((end - start) / 60_000L).toInt()), milestone = false, allDay = !startHasTime)
}

/**
 * Gantt'ta sürüklenen çubuğun yeni zamanını tarihlere çevirir.
 * Taşıma (Move) son tarihi de birlikte kaydırır; uçtan çekmek gerekiyorsa son tarih oluşturur.
 * Yalnız son tarihi olan görevde (◆) baş ucunu çekmek başlangıç tarihi ekler, görev çubuğa döner.
 */
fun TaskDates.withSpan(span: Span, handle: DragHandle, timeZone: TimeZone): TaskDates {
    if (startAt == null) {
        if (dueAt == null) return this
        if (handle == DragHandle.Start) {
            val start = if (dueHasTime) span.startMs else localDayStart(span.startMs, timeZone)
            return copy(startAt = start, startHasTime = dueHasTime)
        }
        return copy(dueAt = if (dueHasTime) span.startMs else localDayStart(span.startMs, timeZone))
    }
    val start = if (startHasTime) span.startMs else localDayStart(span.startMs, timeZone)
    val needDue = dueAt != null || handle != DragHandle.Move
    if (!needDue) return copy(startAt = start)
    val dueTimed = if (dueAt != null) dueHasTime else startHasTime
    val due = if (dueTimed) span.endMs else localDayStart(span.endMs - 1, timeZone)
    return copy(startAt = start, dueAt = due, dueHasTime = dueTimed)
}

/** Tarihleri [days] gün kaydırır; saatler yerel saate göre korunur. */
fun TaskDates.shiftedDays(days: Int, timeZone: TimeZone): TaskDates {
    if (days == 0) return this
    fun shift(ms: Long?): Long? = ms?.let {
        val l = Instant.fromEpochMilliseconds(it).toLocalDateTime(timeZone)
        LocalDateTime(l.date.plus(days, DateTimeUnit.DAY), l.time).toInstant(timeZone).toEpochMilliseconds()
    }
    return copy(startAt = shift(startAt), dueAt = shift(dueAt))
}

/** Tekrar eden görevin bir sonraki tekrarının tarihleri (ilk tarihe göre). Tarih yoksa null. */
fun TaskDates.nextOccurrence(rule: Recurrence, timeZone: TimeZone): TaskDates? {
    val anchorMs = firstAt ?: return null
    val anchor = Instant.fromEpochMilliseconds(anchorMs).toLocalDateTime(timeZone).date
    val next = rule.nextAfter(anchor, anchor) ?: return null
    return shiftedDays(anchor.daysUntil(next), timeZone)
}

/** Gantt'ta soluk gösterilecek gelecek tekrarlar ([untilMs]'e kadar, en çok [max] tane). */
fun TaskDates.futureOccurrences(rule: Recurrence, untilMs: Long, timeZone: TimeZone, max: Int = 60): List<TaskDates> {
    val out = ArrayList<TaskDates>()
    var cur = this
    while (out.size < max) {
        val n = cur.nextOccurrence(rule, timeZone) ?: break
        val at = n.firstAt ?: break
        if (at > untilMs) break
        out += n
        cur = n
    }
    return out
}
