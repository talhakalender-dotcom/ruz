package com.talha.ruz.data

import com.talha.ruz.recur.Recurrence
import com.talha.ruz.tasks.TaskDates
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** Görev listesi (bir sekme). [isQuick]: "Hızlı notlar", silinemez. */
data class RuzList(
    val id: String,
    val name: String,
    val order: Double,
    val isQuick: Boolean = false,
    /** Liste "Tarih"e göre mi sıralı (yoksa "Benim sıram"). */
    val sortByDate: Boolean = false,
    val createdAt: Long = 0,
    val deletedAt: Long? = null,
)

/** Bir görev. [parentId] doluysa alt görevdir (tek kademe). */
data class RuzTask(
    val id: String,
    val listId: String,
    val parentId: String? = null,
    val title: String,
    val notes: String = "",
    val starred: Boolean = false,
    val done: Boolean = false,
    val doneAt: Long? = null,
    val dates: TaskDates = TaskDates(),
    val order: Double = 0.0,
    /** Alt görevleri gizli (listede tek satır). */
    val collapsed: Boolean = false,
    /** Hatırlatma: null = varsayılan (15 dk önce / saatsizse o sabah 09:00), -1 = kapalı, diğerleri dakika. */
    val reminderMinBefore: Int? = null,
    val repeat: Recurrence? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val deletedAt: Long? = null,
    /** İlerleme yüzdesi (0–100). Alt görevi olan üst görevde gösterilen değer [progressOf] ile hesaplanır. */
    val progress: Int = 0,
) {
    val isSubtask: Boolean get() = parentId != null
    val hasDates: Boolean get() = !dates.isEmpty
}

/**
 * Gösterilecek ilerleme: tamamlanmış görev %100; alt görevi olan üst görevde alt görevlerin ortalaması
 * (tamamlananlar %100 sayılır); diğerlerinde girilen değer.
 */
fun progressOf(task: RuzTask, children: List<RuzTask>): Int = when {
    task.done -> 100
    children.isNotEmpty() -> children.sumOf { if (it.done) 100 else it.progress } / children.size
    else -> task.progress
}

data class RuzLink(
    val id: String,
    val predecessorId: String,
    val successorId: String,
    val deletedAt: Long? = null,
)

internal fun newId(): String = Uuid.random().toString()

internal fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()
