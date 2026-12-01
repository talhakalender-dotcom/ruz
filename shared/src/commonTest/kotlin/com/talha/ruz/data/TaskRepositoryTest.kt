package com.talha.ruz.data

import com.talha.ruz.recur.Freq
import com.talha.ruz.recur.Recurrence
import com.talha.ruz.tasks.TaskDates
import com.talha.ruz.tasks.TreeMove
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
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

    @Test fun newTasksGoToEnd() = runTest {
        val r = repo()
        val l = r.addList("Yapılacaklar")
        val a = r.addTask(l, "A")
        val b = r.addTask(l, "B")
        val c1 = r.addTask(l, "C1", parentId = a)
        val c2 = r.addTask(l, "C2", parentId = a)
        val top = r.open(l).filter { it.parentId == null }.map { it.id }
        assertEquals(listOf(a, b), top)
        assertEquals(listOf(c1, c2), r.open(l).filter { it.parentId == a }.map { it.id })
    }

    @Test fun moveReordersAndIndents() = runTest {
        val r = repo()
        val l = r.addList("L")
        val a = r.addTask(l, "A")
        val b = r.addTask(l, "B")
        val c = r.addTask(l, "C") // sıra: A, B, C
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

    private fun dayMs(offset: Int): Long {
        val today = Clock.System.now().toLocalDateTime(tz).date
        return today.plus(offset, DateTimeUnit.DAY).atStartOfDayIn(tz).toEpochMilliseconds()
    }

    @Test fun postponeShiftsWholeSpanAndSuccessors() = runTest {
        val r = repo()
        val l = r.addList("L")
        // 3 gün önce başlayıp dün bitmesi gereken 3 günlük iş ve ona bağlı ardıl.
        val kalip = r.addTask(l, "Kalıp", dates = TaskDates(dayMs(-3), false, dayMs(-1), false))
        val beton = r.addTask(l, "Beton", dates = TaskDates(dayMs(0), false))
        r.addLink(kalip, beton)
        val previous = r.postpone(kalip, days = 1)
        val byId = r.tasks.first().associateBy { it.id }
        assertEquals(TaskDates(dayMs(1), false, dayMs(3), false), byId.getValue(kalip).dates)
        assertEquals(dayMs(4), byId.getValue(beton).dates.startAt)
        // Geri al: eski tarihler.
        r.setDates(previous)
        val back = r.tasks.first().associateBy { it.id }
        assertEquals(TaskDates(dayMs(-3), false, dayMs(-1), false), back.getValue(kalip).dates)
        assertEquals(dayMs(0), back.getValue(beton).dates.startAt)
    }

    @Test fun postponeUndatedGivesDate() = runTest {
        val r = repo()
        val l = r.addList("L")
        val t = r.addTask(l, "Tarihsiz")
        r.postpone(t, days = 7)
        assertEquals(TaskDates(dayMs(7), false), r.tasks.first().first { it.id == t }.dates)
    }

    @Test fun backupRoundTripAndRestore() = runTest {
        val r = repo()
        val q = r.ensureQuickList()
        val l = r.addList("Şantiye")
        val p = r.addTask(l, "Kalıp", notes = "B blok", dates = TaskDates(ms(1), false, ms(3), false))
        val k = r.addTask(l, "Donatı", parentId = p)
        r.setProgress(k, 60)
        r.addTask(q, "Not")
        val b = r.addTask(l, "Beton", dates = TaskDates(ms(4), false))
        r.addLink(p, b)
        r.setDone(r.addTask(l, "Bitmiş"), true)

        val text = Backup.encode(r.exportAll(), now = 123L)
        val (data, info) = assertNotNull(Backup.decode(text))
        assertEquals(2, info.lists)
        assertEquals(5, info.tasks)
        assertEquals(123L, info.createdAt)

        // Başka telefona (boş uygulamaya) geri yükle: her şey aynı gelir.
        val other = repo()
        other.ensureQuickList()
        other.replaceAll(data)
        suspend fun MemoryTaskRepository.shape() =
            Triple(
                lists.first().map { it.id to it.name }.toSet(),
                tasks.first().map { listOf(it.id, it.listId, it.parentId, it.title, it.notes, it.done, it.dates, it.progress) }.toSet(),
                links.first().map { it.predecessorId to it.successorId }.toSet(),
            )
        assertEquals(r.shape(), other.shape())
        assertEquals(1, other.lists.first().count { it.isQuick })
        assertNull(Backup.decode("{\"merhaba\": 1}"))
        assertNull(Backup.decode("bozuk"))
    }

    @Test fun progressOfParentFollowsChildren() = runTest {
        val r = repo()
        val l = r.addList("L")
        val p = r.addTask(l, "Üst")
        val a = r.addTask(l, "A", parentId = p)
        val b = r.addTask(l, "B", parentId = p)
        r.setProgress(a, 40)
        r.setDone(b, true)
        r.setProgress(p, 130) // sınırlanır
        val all = r.tasks.first()
        val parent = all.first { it.id == p }
        assertEquals(100, parent.progress)
        assertEquals(70, progressOf(parent, all.filter { it.parentId == p }))
        assertEquals(40, progressOf(all.first { it.id == a }, emptyList()))
    }
}
