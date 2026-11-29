package com.talha.ruz.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.talha.ruz.data.RuzTask
import com.talha.ruz.tasks.TaskDates
import com.talha.ruz.tasks.nextDayStart
import com.talha.ruz.ui.plan.TurkishDayShort
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

val TurkishMonthShort = listOf("Oca", "Şub", "Mar", "Nis", "May", "Haz", "Tem", "Ağu", "Eyl", "Eki", "Kas", "Ara")
val TurkishMonthLong = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")
val TurkishDayLong = listOf("Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar")

fun localNow(): LocalDateTime = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())

fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

/** Yarım dakikada bir yenilenen şimdiki zaman; etiketler ("Bugün", "Yarın") gece yarısı kendiliğinden değişir. */
@Composable
fun rememberNow(): LocalDateTime {
    var now by remember { mutableStateOf(localNow()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = localNow()
        }
    }
    return now
}

/** "Bugün", "Yarın", "Cmt 29 Kas", başka yılsa "Pzt 4 Oca 2027". */
fun dayLabel(d: LocalDate, today: LocalDate): String = when (d) {
    today -> "Bugün"
    today.plus(1, DateTimeUnit.DAY) -> "Yarın"
    today.minus(1, DateTimeUnit.DAY) -> "Dün"
    else -> buildString {
        append(TurkishDayShort[d.dayOfWeek.isoDayNumber - 1]).append(' ')
        append(d.day).append(' ').append(TurkishMonthShort[d.month.ordinal])
        if (d.year != today.year) append(' ').append(d.year)
    }
}

/** Detay ekranı için uzun tarih: "2 Aralık 2026 Çarşamba". */
fun longDayLabel(d: LocalDate): String =
    "${d.day} ${TurkishMonthLong[d.month.ordinal]} ${d.year} ${TurkishDayLong[d.dayOfWeek.isoDayNumber - 1]}"

fun hhmm(t: LocalTime): String = "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"

fun epochToLocal(ms: Long): LocalDateTime =
    Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault())

/** "Yarın 14:00" ya da "Cmt 29 Kas". */
fun pointLabel(ms: Long, hasTime: Boolean, today: LocalDate): String {
    val l = epochToLocal(ms)
    val day = dayLabel(l.date, today)
    return if (hasTime) "$day ${hhmm(l.time)}" else day
}

/** Listede görevin altındaki küçük tarih etiketi: "Yarın 14:00", "Son: 15 Ara", "2 Ara → 5 Ara". */
fun datesLabel(d: TaskDates, today: LocalDate): String? {
    val s = d.startAt
    val e = d.dueAt
    return when {
        s != null && e != null -> pointLabel(s, d.startHasTime, today) + " → " + pointLabel(e, d.dueHasTime, today)
        s != null -> pointLabel(s, d.startHasTime, today)
        e != null -> "Son: " + pointLabel(e, d.dueHasTime, today)
        else -> null
    }
}

/** Son tarihi geçti mi? (Saatsiz son tarih gün bitince geçer.) */
fun RuzTask.isOverdue(now: Long, tz: TimeZone = TimeZone.currentSystemDefault()): Boolean {
    if (done) return false
    val at = dates.dueAt ?: return false
    val end = if (dates.dueHasTime) at else nextDayStart(at, tz)
    return end <= now
}
