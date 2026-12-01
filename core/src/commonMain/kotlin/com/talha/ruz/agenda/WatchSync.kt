package com.talha.ruz.agenda

import com.talha.ruz.tasks.TaskDates

/** Telefon ile saat arasındaki Bluetooth (Wear Data Layer) yolları. Bulut kullanılmaz. */
object WatchPaths {
    /** Telefon → saat: açık ve tarihli görevler (veri öğesi). */
    const val AGENDA = "/ruz/agenda"
    /** Saat → telefon: görevi tamamla (ileti, içerik görev kimliği). */
    const val DONE = "/ruz/done"
    /** Saat → telefon: Hızlı notlar'a ekle (ileti, içerik metin). */
    const val ADD = "/ruz/add"
    /** Saat → telefon: görevi ileri al (ileti, içerik "kimlik|gün"; 1 = yarına, 7 = haftaya). */
    const val POSTPONE = "/ruz/postpone"
}

/**
 * Gündemin saate gönderilen hali: veri haritasına (DataMap) koyulabilen düz diziler.
 * Boş tarih [NONE] ile, saat bilgisi [flags] bitleriyle (1: başlangıç saatli, 2: son tarih saatli) taşınır.
 */
class AgendaPayload(
    val ids: Array<String>,
    val titles: Array<String>,
    val starts: LongArray,
    val dues: LongArray,
    val flags: LongArray,
) {
    fun tasks(): List<AgendaTask> = ids.indices.mapNotNull { i ->
        if (i >= titles.size || i >= starts.size || i >= dues.size || i >= flags.size) return@mapNotNull null
        AgendaTask(
            id = ids[i],
            title = titles[i],
            dates = TaskDates(
                startAt = starts[i].takeIf { it != NONE },
                startHasTime = flags[i] and 1L != 0L,
                dueAt = dues[i].takeIf { it != NONE },
                dueHasTime = flags[i] and 2L != 0L,
            ),
        )
    }

    companion object {
        const val NONE = Long.MIN_VALUE

        fun of(tasks: List<AgendaTask>) = AgendaPayload(
            ids = tasks.map { it.id }.toTypedArray(),
            titles = tasks.map { it.title }.toTypedArray(),
            starts = LongArray(tasks.size) { tasks[it].dates.startAt ?: NONE },
            dues = LongArray(tasks.size) { tasks[it].dates.dueAt ?: NONE },
            flags = LongArray(tasks.size) {
                val d = tasks[it].dates
                (if (d.startHasTime) 1L else 0L) or (if (d.dueHasTime) 2L else 0L)
            },
        )
    }
}
