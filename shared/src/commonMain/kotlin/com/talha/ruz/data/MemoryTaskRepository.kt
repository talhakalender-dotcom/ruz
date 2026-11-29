package com.talha.ruz.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.TimeZone

/** Bellekte çalışan depo: tarayıcı deneme sürümü ve testler. Sayfa yenilenince sıfırlanır. */
class MemoryTaskRepository(
    lists: List<RuzList> = emptyList(),
    tasks: List<RuzTask> = emptyList(),
    links: List<RuzLink> = emptyList(),
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
) : TaskRepository() {
    private val listState = MutableStateFlow(lists)
    private val taskState = MutableStateFlow(tasks)
    private val linkState = MutableStateFlow(links)

    override val timeZone: TimeZone get() = zone

    override val allLists: Flow<List<RuzList>> get() = listState
    override val allTasks: Flow<List<RuzTask>> get() = taskState
    override val allLinks: Flow<List<RuzLink>> get() = linkState

    override suspend fun snapshot(): Snapshot = Snapshot(listState.value, taskState.value, linkState.value)

    override suspend fun write(lists: Collection<RuzList>, tasks: Collection<RuzTask>, links: Collection<RuzLink>) {
        if (lists.isNotEmpty()) listState.value = merge(listState.value, lists) { it.id }
        if (tasks.isNotEmpty()) taskState.value = merge(taskState.value, tasks) { it.id }
        if (links.isNotEmpty()) linkState.value = merge(linkState.value, links) { it.id }
    }

    private fun <T> merge(old: List<T>, changed: Collection<T>, key: (T) -> String): List<T> {
        val byKey = changed.associateBy(key)
        val kept = old.map { byKey[key(it)] ?: it }
        val oldKeys = old.map(key).toSet()
        return kept + changed.filter { key(it) !in oldKeys }
    }
}
