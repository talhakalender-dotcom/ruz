package com.talha.ruz.data

import com.talha.ruz.tasks.TaskDates
import com.talha.ruz.tasks.TreeMove
import com.talha.ruz.tasks.nextOccurrence
import com.talha.ruz.tasks.shiftedDays
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Depodaki her şey (silinenler dahil). */
data class Snapshot(
    val lists: List<RuzList>,
    val tasks: List<RuzTask>,
    val links: List<RuzLink>,
)

/**
 * Verinin tek kapısı; bütün kurallar burada, bir kez yazılı.
 * Saklama işini alt sınıf yapar: telefonda [SqlTaskRepository] (SQLite), tarayıcıda [MemoryTaskRepository].
 */
abstract class TaskRepository {
    protected abstract val allLists: Flow<List<RuzList>>
    protected abstract val allTasks: Flow<List<RuzTask>>
    protected abstract val allLinks: Flow<List<RuzLink>>

    protected abstract suspend fun snapshot(): Snapshot

    /** Değişen kayıtları tek seferde yazar (eklenen ya da güncellenen, kimliğe göre). */
    protected abstract suspend fun write(lists: Collection<RuzList>, tasks: Collection<RuzTask>, links: Collection<RuzLink>)

    open val timeZone: TimeZone get() = TimeZone.currentSystemDefault()

    // lazy: alt sınıfın alanları kurulmadan okunmasın.

    /** Hızlı notlar önce, sonra kullanıcının sırası. */
    val lists: Flow<List<RuzList>> by lazy {
        allLists.map { all ->
            all.filter { it.deletedAt == null }.sortedWith(compareBy({ !it.isQuick }, { it.order }, { it.createdAt }))
        }
    }

    val tasks: Flow<List<RuzTask>> by lazy { allTasks.map { all -> all.filter { it.deletedAt == null } } }

    val links: Flow<List<RuzLink>> by lazy { allLinks.map { all -> all.filter { it.deletedAt == null } } }

    private val mutex = Mutex()

    /** Değişiklikleri toplar; işlem sonunda tek seferde yazılır. Aynı işlemde sonraki okumalar güncel hâli görür. */
    protected inner class Tx(private val base: Snapshot) {
        val lists = LinkedHashMap<String, RuzList>()
        val tasks = LinkedHashMap<String, RuzTask>()
        val links = LinkedHashMap<String, RuzLink>()
        val now: Long = nowMillis()

        fun allLists(): List<RuzList> = base.lists.map { lists[it.id] ?: it } + lists.values.filter { l -> base.lists.none { it.id == l.id } }
        fun allTasks(): List<RuzTask> = base.tasks.map { tasks[it.id] ?: it } + tasks.values.filter { t -> base.tasks.none { it.id == t.id } }
        fun allLinks(): List<RuzLink> = base.links.map { links[it.id] ?: it } + links.values.filter { l -> base.links.none { it.id == l.id } }

        fun activeTasks(): List<RuzTask> = allTasks().filter { it.deletedAt == null }
        fun task(id: String): RuzTask? = tasks[id] ?: base.tasks.firstOrNull { it.id == id }
        fun list(id: String): RuzList? = lists[id] ?: base.lists.firstOrNull { it.id == id }

        fun put(t: RuzTask) {
            tasks[t.id] = t.copy(updatedAt = now)
        }

        fun put(l: RuzList) {
            lists[l.id] = l
        }

        fun put(l: RuzLink) {
            links[l.id] = l
        }

        /** Listede, aynı üstün altındaki açık kardeşler (sırayla). */
        fun siblings(listId: String, parentId: String?, exceptId: String? = null): List<RuzTask> =
            activeTasks().filter { it.listId == listId && it.parentId == parentId && !it.done && it.id != exceptId }
                .sortedWith(compareBy({ it.order }, { it.createdAt }))

        fun children(parentId: String): List<RuzTask> = activeTasks().filter { it.parentId == parentId }
    }

    protected suspend fun <T> change(block: Tx.() -> T): T = mutex.withLock {
        val tx = Tx(snapshot())
        val result = tx.block()
        if (tx.lists.isNotEmpty() || tx.tasks.isNotEmpty() || tx.links.isNotEmpty()) {
            write(tx.lists.values, tx.tasks.values, tx.links.values)
        }
        result
    }

    // ---- listeler ----

    /** Hızlı notlar listesi yoksa oluşturur; kimliğini döndürür. */
    suspend fun ensureQuickList(): String = change {
        allLists().firstOrNull { it.isQuick && it.deletedAt == null }?.id
            ?: RuzList(newId(), QUICK_LIST_NAME, order = 0.0, isQuick = true, createdAt = now).also { put(it) }.id
    }

    suspend fun addList(name: String): String = change {
        val order = (allLists().filter { it.deletedAt == null }.maxOfOrNull { it.order } ?: 0.0) + 1.0
        RuzList(newId(), name.trim(), order, createdAt = now).also { put(it) }.id
    }

    suspend fun renameList(id: String, name: String) = change {
        list(id)?.let { put(it.copy(name = name.trim())) }
        Unit
    }

    suspend fun setSortByDate(id: String, byDate: Boolean) = change {
        list(id)?.let { put(it.copy(sortByDate = byDate)) }
        Unit
    }

    /** Listeyi ve içindeki görevleri siler (Hızlı notlar silinmez). "Geri al" için [restoreList]. */
    suspend fun deleteList(id: String) = change {
        val l = list(id) ?: return@change
        if (l.isQuick) return@change
        put(l.copy(deletedAt = now))
        activeTasks().filter { it.listId == id }.forEach { put(it.copy(deletedAt = now)) }
    }

    suspend fun restoreList(id: String) = change {
        val l = list(id) ?: return@change
        val at = l.deletedAt ?: return@change
        put(l.copy(deletedAt = null))
        allTasks().filter { it.listId == id && it.deletedAt == at }.forEach { put(it.copy(deletedAt = null)) }
    }

    // ---- görevler ----

    /** Üst görev listenin en üstüne, alt görev üstünün altındakilerin sonuna eklenir. */
    suspend fun addTask(
        listId: String,
        title: String,
        parentId: String? = null,
        notes: String = "",
        starred: Boolean = false,
        dates: TaskDates = TaskDates(),
    ): String = change {
        val sib = siblings(listId, parentId)
        // Google Görevler'den farklı olarak yeni görev listenin (ya da üst görevin) sonuna eklenir.
        val order = (sib.lastOrNull()?.order ?: -1.0) + 1.0
        val t = RuzTask(
            id = newId(), listId = listId, parentId = parentId, title = title.trim(), notes = notes.trim(),
            starred = starred, dates = dates, order = order, createdAt = now,
        )
        put(t)
        t.id
    }

    /** Detay ekranındaki düzenlenebilir alanları yazar (başlık, ayrıntı, yıldız, tarihler, hatırlatma, tekrar). */
    suspend fun saveTask(task: RuzTask) = change {
        val cur = task(task.id) ?: return@change
        put(
            cur.copy(
                title = task.title.trim(), notes = task.notes, starred = task.starred, dates = task.dates,
                reminderMinBefore = task.reminderMinBefore, repeat = task.repeat, progress = task.progress,
            ),
        )
    }

    suspend fun setStarred(id: String, starred: Boolean) = change {
        task(id)?.let { put(it.copy(starred = starred)) }
        Unit
    }

    suspend fun setCollapsed(id: String, collapsed: Boolean) = change {
        task(id)?.let { put(it.copy(collapsed = collapsed)) }
        Unit
    }

    /**
     * Tamamlar ya da geri açar.
     * - Üst görev tamamlanınca alt görevleri de tamamlanır.
     * - Tamamlanmış üstün alt görevi geri açılınca üstü de açılır.
     * - Tekrar eden görev tamamlanınca sıradaki tekrar yeni görev olarak eklenir; kimliği döner.
     */
    suspend fun setDone(id: String, done: Boolean): String? = change {
        val t = task(id) ?: return@change null
        if (t.done == done) return@change null
        if (!done) {
            put(t.copy(done = false, doneAt = null))
            t.parentId?.let { p -> task(p)?.takeIf { it.done }?.let { put(it.copy(done = false, doneAt = null)) } }
            return@change null
        }
        var nextId: String? = null
        val rule = t.repeat
        if (rule != null) {
            val nextDates = t.dates.nextOccurrence(rule, timeZone)
            if (nextDates != null) {
                val next = t.copy(id = newId(), done = false, doneAt = null, dates = nextDates, createdAt = now, collapsed = false)
                put(next)
                nextId = next.id
            }
        }
        put(t.copy(done = true, doneAt = now, repeat = if (nextId != null) null else t.repeat))
        if (t.parentId == null) children(t.id).filter { !it.done }.forEach { put(it.copy(done = true, doneAt = now)) }
        nextId
    }

    /** Sürükle-bırak: görevi (gerekirse başka listeye) [move]'daki yere taşır; alt görevleri onunla gider. */
    suspend fun moveTask(id: String, listId: String, move: TreeMove) = change {
        val t = task(id) ?: return@change
        val hasChildren = children(id).isNotEmpty()
        val parentId = if (hasChildren) null else move.parentId?.takeIf { it != id }
        val sib = siblings(listId, parentId, exceptId = id)
        val k = if (move.siblingIndex < 0) sib.size else move.siblingIndex.coerceIn(0, sib.size)
        val order = when {
            sib.isEmpty() -> 0.0
            k == 0 -> sib.first().order - 1.0
            k >= sib.size -> sib.last().order + 1.0
            else -> (sib[k - 1].order + sib[k].order) / 2.0
        }
        put(t.copy(listId = listId, parentId = parentId, order = order))
        if (t.listId != listId) children(id).forEach { put(it.copy(listId = listId)) }
    }

    /** Detaydaki liste seçici: görevi başka listenin sonuna taşır (alt görevse üst seviye olur). */
    suspend fun moveToList(id: String, listId: String) = change {
        val t = task(id) ?: return@change
        if (t.listId == listId && t.parentId == null) return@change
        val last = siblings(listId, null, exceptId = id).lastOrNull()?.order ?: -1.0
        put(t.copy(listId = listId, parentId = null, order = last + 1.0))
        children(id).forEach { put(it.copy(listId = listId)) }
    }

    /** Görevi alt görevleriyle siler. "Geri al" için [restoreTask]. */
    suspend fun deleteTask(id: String) = change {
        val t = task(id) ?: return@change
        put(t.copy(deletedAt = now))
        children(id).forEach { put(it.copy(deletedAt = now)) }
        allLinks().filter { it.deletedAt == null && (it.predecessorId == id || it.successorId == id) }
            .forEach { put(it.copy(deletedAt = now)) }
    }

    suspend fun restoreTask(id: String) = change {
        val t = task(id) ?: return@change
        val at = t.deletedAt ?: return@change
        put(t.copy(deletedAt = null))
        allTasks().filter { it.parentId == id && it.deletedAt == at }.forEach { put(it.copy(deletedAt = null)) }
        allLinks().filter { it.deletedAt == at && (it.predecessorId == id || it.successorId == id) }
            .forEach { put(it.copy(deletedAt = null)) }
    }

    /** Listedeki tamamlanmış görevleri siler; "Geri al" için kimliklerini döndürür. */
    suspend fun clearCompleted(listId: String): List<String> = change {
        val done = activeTasks().filter { it.listId == listId && it.done }
        done.forEach { put(it.copy(deletedAt = now)) }
        done.map { it.id }
    }

    suspend fun restoreTasks(ids: List<String>) = change {
        ids.forEach { id -> task(id)?.let { put(it.copy(deletedAt = null)) } }
    }

    /** Gantt'tan gelen tarih değişiklikleri (zamanlama motorunun sonucu dahil). */
    suspend fun setDates(changes: Map<String, TaskDates>) = change {
        changes.forEach { (id, d) -> task(id)?.let { put(it.copy(dates = d)) } }
    }

    /**
     * "Yarına at": görevin ilk tarihi bugünden [days] gün sonrasına alınır, süresi korunur (çok günlük iş bütün olarak kayar).
     * Bağlı ardıllar Gantt'taki gibi birlikte kayar. Tarihi yoksa o güne saatsiz tarih verilir.
     * "Geri al" için değişen görevlerin eski tarihlerini döndürür ([setDates] ile geri yazılır).
     */
    suspend fun postpone(id: String, days: Int): Map<String, TaskDates> = change {
        val t = task(id) ?: return@change emptyMap()
        val tz = timeZone
        fun dateOf(ms: Long) = Instant.fromEpochMilliseconds(ms).toLocalDateTime(tz).date
        val target = dateOf(now).plus(days, DateTimeUnit.DAY)
        val newDates = t.dates.firstAt?.let { t.dates.shiftedDays(dateOf(it).daysUntil(target), tz) }
            ?: TaskDates(startAt = target.atStartOfDayIn(tz).toEpochMilliseconds())
        val plan = planChange(activeTasks(), allLinks().filter { it.deletedAt == null }, mapOf(id to newDates), tz)
        plan.dates.forEach { (tid, d) -> task(tid)?.let { put(it.copy(dates = d)) } }
        plan.previous
    }

    /** İlerleme yüzdesi (0–100, 10'luk adımlarla kaydırıcıdan). */
    suspend fun setProgress(id: String, percent: Int) = change {
        task(id)?.let { put(it.copy(progress = percent.coerceIn(0, 100))) }
        Unit
    }

    // ---- bağlar ----

    suspend fun addLink(predecessorId: String, successorId: String): String = change {
        val existing = allLinks().firstOrNull { it.predecessorId == predecessorId && it.successorId == successorId }
        val l = (existing ?: RuzLink(newId(), predecessorId, successorId)).copy(deletedAt = null)
        put(l)
        l.id
    }

    suspend fun deleteLink(id: String) = change {
        allLinks().firstOrNull { it.id == id }?.let { put(it.copy(deletedAt = now)) }
        Unit
    }

    // ---- yedek ----

    /** Yedeklenecek her şey (silinenler hariç); [Backup.encode] metne çevirir. */
    suspend fun exportAll(): Snapshot = mutex.withLock {
        val s = snapshot()
        Snapshot(s.lists.filter { it.deletedAt == null }, s.tasks.filter { it.deletedAt == null }, s.links.filter { it.deletedAt == null })
    }

    /**
     * Yedekten geri yükler: şu anki kayıtların yerine yedektekiler gelir.
     * Yedekte olmayan kayıtlar silinmiş işaretlenir (veritabanından atılmaz). "Geri al" için önceki hâl [exportAll] ile alınır.
     */
    suspend fun replaceAll(data: Snapshot) = change {
        val listIds = data.lists.map { it.id }.toSet()
        val taskIds = data.tasks.map { it.id }.toSet()
        val linkIds = data.links.map { it.id }.toSet()
        allLists().filter { it.deletedAt == null && it.id !in listIds }.forEach { put(it.copy(deletedAt = now)) }
        allTasks().filter { it.deletedAt == null && it.id !in taskIds }.forEach { put(it.copy(deletedAt = now)) }
        allLinks().filter { it.deletedAt == null && it.id !in linkIds }.forEach { put(it.copy(deletedAt = now)) }
        data.lists.forEach { put(it.copy(deletedAt = null)) }
        data.tasks.forEach { put(it.copy(deletedAt = null)) }
        data.links.forEach { put(it.copy(deletedAt = null)) }
    }

    companion object {
        const val QUICK_LIST_NAME = "Hızlı notlar"
    }
}
