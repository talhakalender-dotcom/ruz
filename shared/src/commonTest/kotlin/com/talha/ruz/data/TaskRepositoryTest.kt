package com.talha.ruz.data

import com.talha.ruz.recur.Freq
import com.talha.ruz.recur.Recurrence
import com.talha.ruz.tasks.TaskDates
import com.talha.ruz.tasks.TreeMove
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TaskRepositoryTest {
    private val tz = TimeZone.UTC
    private fun repo() = MemoryTaskRepository(zone = tz)
    private fun ms(d: Int, month: Int = 12) = LocalDateTime(2026, month, d, 0, 0).toInstant(tz).toEpochMilliseconds()

    private suspend fun MemoryTaskRepository.open(listId: String) =
        tasks.first().filter { it.listId == listId && !it.done }.sortedBy { it.order }

    @Test fun quickListIsCreatedOnce() = runTest {
        val r = repo()
        val a = r.ensureQuickList()
        val b = r.ensureQuickList()
        assertEquals(a, b)
        assertEquals(listOf(TaskRepository.QUICK_LIST_NAME), r.lists.first().map { it.name })
        r.deleteList(a) // silinemez
        assertEquals(1, r.lists.first().size)
    }

    @Test fun newTopLevelGoesToTopSubtaskToEnd() = runTest {
        val r = repo()
        val l = r.addList("Yapılacaklar")
        val a = r.addTask(l, "A")
        val b = r.addTask(l, "B")
        val c1 = r.addTask(l, "C1", parentId = a)
        val c2 = r.addTask(l, "C2", parentId = a)
        val top = r.open(l).filter { it.parentId == null }.map { it.id }
        assertEquals(listOf(b, a), top)
        assertEquals(listOf(c1, c2), r.open(l).filter { it.parentId == a }.map { it.id })
    }

    @Test fun moveReordersAndIndents() = runTest {
        val r = repo()
        val l = r.addList("L")
        val c = r.addTask(l, "C")
        val b = r.addTask(l, "B")
        val a = r.addTask(l, "A") // sıra: A, B, C
        r.moveTask(a, l, TreeMove(null, 2)) // A en sona
        assertEquals(listOf(b, c, a), r.open(l).map { it.id })
        r.moveTask(a, l, TreeMove(c, 0)) // A, C'nin alt görevi
        assertEquals(c, r.tasks.first().first { it.id == a }.parentId)
    }

    @Test fun completingParentCompletesChildrenAndReopenParent() = runTest {
        val r = repo()
        val l = r.addList("L")
        val p = r.addTask(l, "P")
        val k = r.addTask(l, "K", parentId = p)
        r.setDone(p, true)
        assertTrue(r.tasks.first().first { it.id == k }.done)
        r.setDone(k, false)
        val all = r.tasks.first()
        assertEquals(false, all.first { it.id == p }.done)
    }

    @Test fun recurringCreatesNextOccurrence() = runTest {
        val r = repo()
        val l = r.addList("L")
        val id = r.addTask(l, "Kira", dates = TaskDates(dueAt = ms(15, 11)))
        r.saveTask(r.tasks.first().first { it.id == id }.copy(repeat = Recurrence(Freq.Monthly, monthDay = 15)))
        val next = r.setDone(id, true)
        assertNotNull(next)
        val all = r.tasks.first()
        assertEquals(ms(15, 12), all.first { it.id == next }.dates.dueAt)
        assertNull(all.first { it.id == id }.repeat)
        assertEquals(Recurrence(Freq.Monthly, monthDay = 15), all.first { it.id == next }.repeat)
    }

    @Test fun deleteAndRestoreWithChildren() = runTest {
        val r = repo()
        val l = r.addList("L")
        val p = r.addTask(l, "P")
        r.addTask(l, "K", parentId = p)
        r.deleteTask(p)
        assertEquals(0, r.tasks.first().size)
        r.restoreTask(p)
        assertEquals(2, r.tasks.first().size)
    }

    @Test fun deleteListAndRestore() = runTest {
        val r = repo()
        val l = r.addList("L")
        r.addTask(l, "A")
        r.deleteList(l)
        assertTrue(r.lists.first().none { it.id == l })
        assertEquals(0, r.tasks.first().size)
        r.restoreList(l)
        assertEquals(1, r.tasks.first().size)
    }

    @Test fun moveToAnotherListTakesChildren() = runTest {
        val r = repo()
        val a = r.addList("A")
        val b = r.addList("B")
        val p = r.addTask(a, "P")
        val k = r.addTask(a, "K", parentId = p)
        r.moveToList(p, b)
        val all = r.tasks.first()
        assertEquals(b, all.first { it.id == p }.listId)
        assertEquals(b, all.first { it.id == k }.listId)
        // Alt görev tek başına taşınırsa üst seviye olur.
        r.moveToList(k, a)
        assertNull(r.tasks.first().first { it.id == k }.parentId)
    }

    @Test fun planChangePushesSuccessor() = runTest {
        val r = repo()
        val l = r.addList("L")
        val kalip = r.addTask(l, "Kalıp", dates = TaskDates(ms(1), false, ms(2), false))
        val beton = r.addTask(l, "Beton", dates = TaskDates(ms(3), false))
        r.addLink(kalip, beton)
        val tasks = r.tasks.first()
        val longer = TaskDates(ms(1), false, ms(4), false)
        val change = planChange(tasks, r.links.first(), mapOf(kalip to longer), tz)
        assertEquals(ms(5), change.dates[beton]?.startAt)
        assertEquals(TaskDates(ms(3), false), change.previous[beton])
    }
}
