package com.talha.ruz.data

import com.talha.ruz.gantt.DragHandle
import com.talha.ruz.gantt.SchedLink
import com.talha.ruz.gantt.SchedTask
import com.talha.ruz.gantt.Scheduler
import com.talha.ruz.tasks.GanttSpan
import com.talha.ruz.tasks.TaskDates
import com.talha.ruz.tasks.ganttSpan
import com.talha.ruz.tasks.withSpan
import kotlinx.datetime.TimeZone

/**
 * Gantt'ta yapılacak bir değişiklik: yazılacak tarihler, eklenecek/kaldırılacak bağlar
 * ve "Geri al" için eski tarihler.
 */
class PlanChange(
    val dates: Map<String, TaskDates>,
    val previous: Map<String, TaskDates>,
    val removeLinks: List<RuzLink>,
    val addLink: Pair<String, String>?,
)

fun RuzTask.ganttSpan(timeZone: TimeZone): GanttSpan? = dates.ganttSpan(timeZone)

/**
 * Kullanıcının elle verdiği tarihleri ([overrides]) ve bağ değişikliklerini uygular,
 * zamanlama motoruyla ardılları yerleştirir (ardıl, öncülünün bitişinde başlar) ve hepsini tek değişiklik olarak döndürür.
 */
fun planChange(
    tasks: List<RuzTask>,
    links: List<RuzLink>,
    overrides: Map<String, TaskDates>,
    timeZone: TimeZone,
    removeLinks: List<RuzLink> = emptyList(),
    addLink: Pair<String, String>? = null,
): PlanChange {
    val byId = tasks.associateBy { it.id }
    val current = tasks.associate { it.id to (overrides[it.id] ?: it.dates) }
    val sched = current.mapNotNull { (id, d) -> d.ganttSpan(timeZone)?.let { SchedTask(id, it.span, it.allDay) } }
    val removedIds = removeLinks.map { it.id }.toSet()
    val schedLinks = links.filter { it.id !in removedIds }.map { SchedLink(it.predecessorId, it.successorId) } +
        listOfNotNull(addLink?.let { SchedLink(it.first, it.second) })
    val moved = Scheduler.propagate(sched, schedLinks, timeZone)

    val result = LinkedHashMap(overrides)
    moved.forEach { (id, span) ->
        val base = current.getValue(id)
        result[id] = base.withSpan(span, DragHandle.Move, timeZone)
    }
    val previous = result.keys.filter { it in byId }.associateWith { byId.getValue(it).dates }
    return PlanChange(result, previous, removeLinks, addLink)
}
