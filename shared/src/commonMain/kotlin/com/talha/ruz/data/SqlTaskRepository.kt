package com.talha.ruz.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.talha.ruz.db.Link
import com.talha.ruz.db.RuzDatabase
import com.talha.ruz.db.Task
import com.talha.ruz.db.Task_list
import com.talha.ruz.recur.Recurrence
import com.talha.ruz.tasks.TaskDates
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/**
 * Telefondaki SQLite veritabanı. SQL ayrıntısı burada kalır; kurallar [TaskRepository]'de.
 * [io]: veritabanı işlerinin çalışacağı bağlam (Android'de Dispatchers.IO).
 */
class SqlTaskRepository(
    private val db: RuzDatabase,
    private val io: CoroutineContext,
) : TaskRepository() {
    override val allLists: Flow<List<RuzList>> get() = listFlow
    override val allTasks: Flow<List<RuzTask>> get() = taskFlow
    override val allLinks: Flow<List<RuzLink>> get() = linkFlow

    private val listFlow: Flow<List<RuzList>> by lazy {
        db.taskListQueries.selectAll().asFlow().mapToList(io).map { l -> l.map { it.toDomain() } }
    }
    private val taskFlow: Flow<List<RuzTask>> by lazy {
        db.taskQueries.selectAll().asFlow().mapToList(io).map { l -> l.map { it.toDomain() } }
    }
    private val linkFlow: Flow<List<RuzLink>> by lazy {
        db.linkQueries.selectAll().asFlow().mapToList(io).map { l -> l.map { it.toDomain() } }
    }

    override suspend fun snapshot(): Snapshot = withContext(io) {
        Snapshot(
            db.taskListQueries.selectAll().executeAsList().map { it.toDomain() },
            db.taskQueries.selectAll().executeAsList().map { it.toDomain() },
            db.linkQueries.selectAll().executeAsList().map { it.toDomain() },
        )
    }

    override suspend fun write(lists: Collection<RuzList>, tasks: Collection<RuzTask>, links: Collection<RuzLink>) =
        withContext(io) {
            val now = nowMillis()
            db.transaction {
                lists.forEach { db.taskListQueries.upsert(it.toDb(now)) }
                tasks.forEach { db.taskQueries.upsert(it.toDb()) }
                links.forEach { db.linkQueries.upsert(it.toDb(now)) }
            }
        }
}

private fun Task_list.toDomain() = RuzList(
    id = id, name = name, order = sort_order, isQuick = is_quick, sortByDate = sort_by_date,
    createdAt = created_at, deletedAt = deleted_at,
)

private fun RuzList.toDb(now: Long) = Task_list(
    id = id, name = name, sort_order = order, is_quick = isQuick, sort_by_date = sortByDate,
    created_at = if (createdAt == 0L) now else createdAt, updated_at = now, deleted_at = deletedAt,
)

private fun Task.toDomain() = RuzTask(
    id = id, listId = list_id, parentId = parent_id, title = title, notes = notes, starred = starred,
    done = done, doneAt = done_at,
    dates = TaskDates(start_at, start_has_time, due_at, due_has_time),
    order = sort_order, collapsed = collapsed, reminderMinBefore = reminder_min_before?.toInt(),
    repeat = Recurrence.decode(repeat_rule), createdAt = created_at, updatedAt = updated_at, deletedAt = deleted_at,
    progress = progress.toInt(),
)

private fun RuzTask.toDb() = Task(
    id = id, list_id = listId, parent_id = parentId, title = title, notes = notes, starred = starred,
    done = done, done_at = doneAt,
    start_at = dates.startAt, start_has_time = dates.startHasTime, due_at = dates.dueAt, due_has_time = dates.dueHasTime,
    sort_order = order, collapsed = collapsed, reminder_min_before = reminderMinBefore?.toLong(),
    repeat_rule = repeat?.encode(), created_at = createdAt, updated_at = updatedAt, deleted_at = deletedAt,
    progress = progress.toLong(),
)

private fun Link.toDomain() = RuzLink(id, predecessor_id, successor_id, deleted_at)

private fun RuzLink.toDb(now: Long) = Link(id, predecessorId, successorId, now, now, deletedAt)
