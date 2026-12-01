package com.talha.ruz.data

import com.talha.ruz.recur.Freq
import com.talha.ruz.recur.Recurrence
import com.talha.ruz.tasks.TaskDates
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant

/** Tarayıcı deneme sürümünün örnek verileri (sayfa yenilenince baştan gelir). */
fun sampleRepository(today: LocalDate, tz: TimeZone): MemoryTaskRepository {
    fun day(offset: Int): Long = today.plus(offset, DateTimeUnit.DAY).atStartOfDayIn(tz).toEpochMilliseconds()
    fun at(offset: Int, h: Int, m: Int = 0): Long =
        LocalDateTime(today.plus(offset, DateTimeUnit.DAY), LocalTime(h, m)).toInstant(tz).toEpochMilliseconds()

    val quick = RuzList("quick", TaskRepository.QUICK_LIST_NAME, 0.0, isQuick = true)
    val todo = RuzList("todo", "Yapılacaklar", 1.0)
    val site = RuzList("site", "Şantiye", 2.0)

    var order = 0.0
    fun t(
        id: String,
        list: RuzList,
        title: String,
        parent: String? = null,
        dates: TaskDates = TaskDates(),
        starred: Boolean = false,
        done: Boolean = false,
        repeat: Recurrence? = null,
        notes: String = "",
        progress: Int = 0,
    ) = RuzTask(
        id = id, listId = list.id, parentId = parent, title = title, notes = notes, starred = starred, done = done,
        doneAt = if (done) day(-1) else null, dates = dates, order = order++, repeat = repeat,
        progress = progress,
    )

    val tasks = listOf(
        t("q1", quick, "Balkon için sürgülü cam fikri"),
        t("q2", quick, "Ahmet'i ara, iskele teklifi"),
        t("yap", todo, "YAP"),
        t("yap1", todo, "Gss ve tamamlayıcı sigorta", parent = "yap", dates = TaskDates(dueAt = day(6))),
        t("yap2", todo, "Araç muayenesi randevusu", parent = "yap", dates = TaskDates(at(2, 10), true)),
        t("oku", todo, "OKU"),
        t("oku1", todo, "Aklın Islahı Üzerine", parent = "oku"),
        t("oku2", todo, "Rezonans Kanunu", parent = "oku", starred = true),
        t("oku3", todo, "Varoluşçu Psikoterapi", parent = "oku"),
        t("izle", todo, "İZLE", dates = TaskDates()),
        t("izle1", todo, "Sound of Metal", parent = "izle"),
        t("izle2", todo, "Short Term 12", parent = "izle"),
        t("vergi", todo, "Vergi ödemesi", dates = TaskDates(dueAt = day(9)), starred = true),
        t("kira", todo, "Kira", dates = TaskDates(dueAt = day(4)), repeat = Recurrence(Freq.Monthly)),
        t("kalip", site, "Kalıp", dates = TaskDates(day(-1), false, day(1), false), notes = "B blok, 2. kat döşeme", progress = 60),
        t("iskele", site, "İskele kontrolü", dates = TaskDates(day(-2), false)),
        t("beton", site, "Beton dökümü", dates = TaskDates(day(2), false, day(2), false)),
        t("hakedis", site, "Hakediş", dates = TaskDates(dueAt = day(7))),
        t("toplanti", site, "Şantiye toplantısı", dates = TaskDates(at(1, 9), true, at(1, 10, 30), true)),
        t("ihale", site, "İhale dosyası", done = true, dates = TaskDates(day(-2), false, day(-1), false)),
    )
    val links = listOf(RuzLink("l1", "kalip", "beton"))
    return MemoryTaskRepository(listOf(quick, todo, site), tasks, links, tz)
}
