package com.talha.ruz.data

import com.talha.ruz.recur.Recurrence
import com.talha.ruz.tasks.TaskDates
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Yedek dosyası (JSON): bütün listeler, görevler ve bağlar. Bulut yok; dosyayı kullanıcı istediği yere kopyalar.
 * [version] dosya biçiminin sürümüdür; ileride alan eklenirse eski yedekler de okunur (bilinmeyen alanlar yok sayılır).
 */
@Serializable
class BackupFile(
    val app: String = "Ruz",
    val version: Int = 1,
    val createdAt: Long,
    val lists: List<BackupList>,
    val tasks: List<BackupTask>,
    val links: List<BackupLink>,
)

@Serializable
class BackupList(
    val id: String,
    val name: String,
    val order: Double,
    val isQuick: Boolean = false,
    val sortByDate: Boolean = false,
    val createdAt: Long = 0,
)

@Serializable
class BackupTask(
    val id: String,
    val listId: String,
    val parentId: String? = null,
    val title: String,
    val notes: String = "",
    val starred: Boolean = false,
    val done: Boolean = false,
    val doneAt: Long? = null,
    val startAt: Long? = null,
    val startHasTime: Boolean = false,
    val dueAt: Long? = null,
    val dueHasTime: Boolean = false,
    val order: Double = 0.0,
    val collapsed: Boolean = false,
    val reminderMinBefore: Int? = null,
    val repeat: String? = null,
    val progress: Int = 0,
    val createdAt: Long = 0,
)

@Serializable
class BackupLink(val id: String, val predecessorId: String, val successorId: String)

/** Yedekteki özet (geri yükleme onayında gösterilir). */
class BackupSummary(val createdAt: Long, val lists: Int, val tasks: Int)

object Backup {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = false
    }

    /** Silinmemiş kayıtlardan yedek metni. */
    fun encode(snapshot: Snapshot, now: Long): String {
        val file = BackupFile(
            createdAt = now,
            lists = snapshot.lists.filter { it.deletedAt == null }.map {
                BackupList(it.id, it.name, it.order, it.isQuick, it.sortByDate, it.createdAt)
            },
            tasks = snapshot.tasks.filter { it.deletedAt == null }.map { t ->
                BackupTask(
                    id = t.id, listId = t.listId, parentId = t.parentId, title = t.title, notes = t.notes,
                    starred = t.starred, done = t.done, doneAt = t.doneAt,
                    startAt = t.dates.startAt, startHasTime = t.dates.startHasTime,
                    dueAt = t.dates.dueAt, dueHasTime = t.dates.dueHasTime,
                    order = t.order, collapsed = t.collapsed, reminderMinBefore = t.reminderMinBefore,
                    repeat = t.repeat?.encode(), progress = t.progress, createdAt = t.createdAt,
                )
            },
            links = snapshot.links.filter { it.deletedAt == null }.map { BackupLink(it.id, it.predecessorId, it.successorId) },
        )
        return json.encodeToString(BackupFile.serializer(), file)
    }

    /** Yedek metnini okur; Ruz yedeği değilse ya da bozuksa null. */
    fun decode(text: String): Pair<Snapshot, BackupSummary>? {
        val file = runCatching { json.decodeFromString(BackupFile.serializer(), text) }.getOrNull() ?: return null
        if (file.app != "Ruz") return null
        val listIds = file.lists.map { it.id }.toSet()
        val snapshot = Snapshot(
            lists = file.lists.map { RuzList(it.id, it.name, it.order, it.isQuick, it.sortByDate, it.createdAt) },
            tasks = file.tasks.filter { it.listId in listIds }.map { t ->
                RuzTask(
                    id = t.id, listId = t.listId, parentId = t.parentId, title = t.title, notes = t.notes,
                    starred = t.starred, done = t.done, doneAt = t.doneAt,
                    dates = TaskDates(t.startAt, t.startHasTime, t.dueAt, t.dueHasTime),
                    order = t.order, collapsed = t.collapsed, reminderMinBefore = t.reminderMinBefore,
                    repeat = Recurrence.decode(t.repeat), createdAt = t.createdAt, progress = t.progress.coerceIn(0, 100),
                )
            },
            links = file.links.map { RuzLink(it.id, it.predecessorId, it.successorId) },
        )
        return snapshot to BackupSummary(file.createdAt, snapshot.lists.size, snapshot.tasks.size)
    }
}
