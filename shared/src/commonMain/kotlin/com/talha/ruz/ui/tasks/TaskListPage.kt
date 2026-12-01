package com.talha.ruz.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.talha.ruz.data.RuzList
import com.talha.ruz.data.RuzTask
import com.talha.ruz.data.progressOf
import com.talha.ruz.tasks.TreeMove
import com.talha.ruz.tasks.TreeRow
import com.talha.ruz.tasks.planTreeMove
import com.talha.ruz.ui.common.TaskCheck
import com.talha.ruz.ui.datesLabel
import com.talha.ruz.ui.icons.RuzIcons
import com.talha.ruz.ui.isOverdue
import com.talha.ruz.ui.nowMs
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate

/** Listede görünen satır. */
private data class VisibleRow(val task: RuzTask, val depth: Int, val childCount: Int)

/** Açık görevleri görünüş sırasına dizer: üst görev, (açıksa) altındakiler. */
private fun visibleRows(open: List<RuzTask>, byDate: Boolean): List<VisibleRow> {
    val ids = open.map { it.id }.toSet()
    val cmp: Comparator<RuzTask> = if (byDate) {
        compareBy<RuzTask>({ it.dates.firstAt == null }, { it.dates.firstAt }, { it.order }, { it.createdAt })
    } else {
        compareBy({ it.order }, { it.createdAt })
    }
    val children = open.filter { it.parentId != null && it.parentId in ids }.groupBy { it.parentId!! }
    val tops = open.filter { it.parentId == null || it.parentId !in ids }.sortedWith(cmp)
    return buildList {
        tops.forEach { p ->
            val kids = children[p.id].orEmpty().sortedWith(cmp)
            add(VisibleRow(p, 0, kids.size))
            if (!p.collapsed) kids.forEach { add(VisibleRow(it, 1, 0)) }
        }
    }
}

/**
 * Bir listenin sayfası: gri zeminde beyaz kart (Google Görevler gibi).
 * Basılı tutup sürükle: sıra değiştir; sağa çek: alt görev yap, sola çek: üst seviyeye çıkar.
 */
@Composable
fun TaskListPage(
    list: RuzList,
    tasks: List<RuzTask>,
    today: LocalDate,
    onToggleDone: (RuzTask) -> Unit,
    onToggleCollapse: (RuzTask) -> Unit,
    onOpen: (RuzTask) -> Unit,
    onMove: (taskId: String, move: TreeMove) -> Unit,
    onSortByDate: (Boolean) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onClearCompleted: () -> Unit,
    onPostpone: (RuzTask) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scroll = rememberScrollState()
    val open = tasks.filter { !it.done }
    val done = tasks.filter { it.done }.sortedByDescending { it.doneAt ?: 0L }
    val rows = visibleRows(open, list.sortByDate)
    val now = nowMs()

    // Sürükleme durumu
    val rowTops = remember { mutableStateMapOf<String, Float>() }
    val rowHeights = remember { mutableStateMapOf<String, Float>() }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var pointerY by remember { mutableFloatStateOf(0f) }
    var viewportTop by remember { mutableFloatStateOf(0f) }
    var viewportBottom by remember { mutableFloatStateOf(0f) }
    var showDone by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }

    val indentPx = with(density) { 48.dp.toPx() }
    val treeRows = rows.map { TreeRow(it.task.id, it.task.parentId, it.childCount > 0) }

    /** Sürüklenen bloğun bırakılacağı yer (kalan satırlar arasında) ve girinti. */
    fun dropPlan(): Pair<Int, Int>? {
        val id = draggingId ?: return null
        val dragged = rows.firstOrNull { it.task.id == id } ?: return null
        val block = if (dragged.depth == 0) rows.filter { it.task.id == id || it.task.parentId == id } else listOf(dragged)
        val blockIds = block.map { it.task.id }.toSet()
        val top = rowTops[id] ?: return null
        val blockH = block.sumOf { (rowHeights[it.task.id] ?: 0f).toDouble() }.toFloat()
        val center = top + dragOffset.y + blockH / 2f
        val rest = rows.filter { it.task.id !in blockIds }
        var index = rest.size
        for ((i, r) in rest.withIndex()) {
            val t = rowTops[r.task.id] ?: continue
            val h = rowHeights[r.task.id] ?: 0f
            if (center < t + h / 2f) {
                index = i
                break
            }
        }
        val indent = when {
            dragOffset.x > indentPx -> 1
            dragOffset.x < -indentPx -> -1
            else -> 0
        }
        return index to indent
    }

    // Hareket işleyicileri satır başına bir kez kurulur; güncel değerleri buradan okur.
    val latestDrop by rememberUpdatedState({ dropPlan() })
    val latestTree by rememberUpdatedState(treeRows)
    val latestMove by rememberUpdatedState(onMove)

    // Kenara yaklaşınca kendiliğinden kaydır.
    LaunchedEffect(draggingId) {
        if (draggingId == null) return@LaunchedEffect
        val edge = with(density) { 56.dp.toPx() }
        while (draggingId != null) {
            val step = when {
                pointerY > viewportBottom - edge -> 14f
                pointerY < viewportTop + edge && scroll.value > 0 -> -14f
                else -> 0f
            }
            if (step != 0f) {
                val used = scroll.scrollBy(step)
                dragOffset = dragOffset.copy(y = dragOffset.y + used)
            }
            delay(16)
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned {
                val b = it.boundsInRoot()
                viewportTop = b.top
                viewportBottom = b.bottom
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                color = colors.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
            ) {
                Column(Modifier.padding(bottom = 8.dp)) {
                    // ---- başlık ----
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            list.name.uppercase(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Box {
                            IconButton(onClick = { sortMenu = true }) {
                                Icon(RuzIcons.Sort, contentDescription = "Sırala", tint = colors.onSurfaceVariant)
                            }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                Text(
                                    "Sıralama ölçütü",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                                DropdownMenuItem(
                                    text = { Text("Benim sıram") },
                                    leadingIcon = { if (!list.sortByDate) Icon(Icons.Filled.Check, null, tint = colors.primary) },
                                    onClick = {
                                        sortMenu = false
                                        onSortByDate(false)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Tarih") },
                                    leadingIcon = { if (list.sortByDate) Icon(Icons.Filled.Check, null, tint = colors.primary) },
                                    onClick = {
                                        sortMenu = false
                                        onSortByDate(true)
                                    },
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Liste menüsü", tint = colors.onSurfaceVariant)
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (!list.isQuick) {
                                    DropdownMenuItem(text = { Text("Listeyi yeniden adlandır") }, onClick = {
                                        menu = false
                                        onRename()
                                    })
                                    DropdownMenuItem(text = { Text("Listeyi sil") }, onClick = {
                                        menu = false
                                        onDelete()
                                    })
                                }
                                DropdownMenuItem(
                                    text = { Text("Tamamlanan görevleri sil") },
                                    enabled = done.isNotEmpty(),
                                    onClick = {
                                        menu = false
                                        onClearCompleted()
                                    },
                                )
                            }
                        }
                    }

                    if (rows.isEmpty()) {
                        Text(
                            if (list.isQuick) "Widget'taki 🎤 ile söylediklerin ve aklına gelenler buraya düşer.\nSağ alttaki + ile ekle."
                            else "Henüz görev yok. Sağ alttaki + ile ekle.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
                        )
                    }

                    // ---- açık görevler ----
                    val plan = dropPlan()
                    val draggedRow = rows.firstOrNull { it.task.id == draggingId }
                    val blockIds = draggedRow?.let { d ->
                        if (d.depth == 0) rows.filter { it.task.id == d.task.id || it.task.parentId == d.task.id }.map { it.task.id }.toSet()
                        else setOf(d.task.id)
                    }.orEmpty()
                    val planned = if (plan != null && draggingId != null) planTreeMove(treeRows, draggingId!!, plan.first, plan.second) else null
                    val rest = rows.filter { it.task.id !in blockIds }
                    // Bırakılacak yerin çizgisi: kalan satırlardan plan.first'ün üstü.
                    val lineBefore = plan?.let { rest.getOrNull(it.first)?.task?.id }
                    val lineAfterLast = plan != null && plan.first >= rest.size

                    Box {
                        Column {
                            rows.forEach { r ->
                                val inBlock = r.task.id in blockIds
                                if (lineBefore == r.task.id) DropLine(child = planned?.parentId != null)
                                TaskRow(
                                    row = r,
                                    today = today,
                                    overdue = r.task.isOverdue(now),
                                    dragging = inBlock,
                                    dragEnabled = !list.sortByDate,
                                    modifier = Modifier
                                        .onGloballyPositioned {
                                            rowTops[r.task.id] = it.positionInParent().y
                                            rowHeights[r.task.id] = it.size.height.toFloat()
                                        }
                                        .then(
                                            if (!list.sortByDate) {
                                                Modifier.pointerInput(r.task.id) {
                                                    detectDragGesturesAfterLongPress(
                                                        onDragStart = { start ->
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            draggingId = r.task.id
                                                            dragOffset = Offset.Zero
                                                            pointerY = viewportTop + (rowTops[r.task.id] ?: 0f) - scroll.value + start.y
                                                        },
                                                        onDragEnd = {
                                                            val id = draggingId
                                                            val p = latestDrop()
                                                            val tree = latestTree
                                                            draggingId = null
                                                            dragOffset = Offset.Zero
                                                            if (id != null && p != null) {
                                                                latestMove(id, planTreeMove(tree, id, p.first, p.second))
                                                            }
                                                        },
                                                        onDragCancel = {
                                                            draggingId = null
                                                            dragOffset = Offset.Zero
                                                        },
                                                        onDrag = { change, amount ->
                                                            change.consume()
                                                            dragOffset += amount
                                                            pointerY += amount.y
                                                        },
                                                    )
                                                }
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .then(
                                            if (inBlock) {
                                                Modifier
                                                    .zIndex(1f)
                                                    .graphicsLayer {
                                                        translationY = dragOffset.y
                                                        translationX = dragOffset.x.coerceIn(-indentPx * 1.3f, indentPx * 1.3f)
                                                    }
                                                    .shadow(6.dp, RoundedCornerShape(8.dp))
                                                    .background(colors.surfaceContainerLow)
                                            } else {
                                                Modifier
                                            },
                                        ),
                                    progress = progressOf(r.task, tasks.filter { it.parentId == r.task.id }),
                                    onToggleDone = { onToggleDone(r.task) },
                                    onToggleCollapse = { onToggleCollapse(r.task) },
                                    onOpen = { onOpen(r.task) },
                                    onPostpone = { onPostpone(r.task) },
                                )
                            }
                            if (lineAfterLast) DropLine(child = planned?.parentId != null)
                        }
                    }

                    // ---- tamamlananlar ----
                    if (done.isNotEmpty()) {
                        HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(top = 4.dp))
                        Row(
                            Modifier.fillMaxWidth().clickable { showDone = !showDone }.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Tamamlananlar (${done.size})",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                if (showDone) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                            )
                        }
                        if (showDone) {
                            done.forEach { t ->
                                DoneRow(t, onToggleDone = { onToggleDone(t) }, onOpen = { onOpen(t) })
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(96.dp))
        }
    }
}

@Composable
private fun DropLine(child: Boolean) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = if (child) 56.dp else 16.dp, end = 16.dp)
            .height(2.dp)
            .background(MaterialTheme.colorScheme.primary),
    )
}

@Composable
private fun TaskRow(
    row: VisibleRow,
    today: LocalDate,
    overdue: Boolean,
    dragging: Boolean,
    dragEnabled: Boolean,
    modifier: Modifier,
    progress: Int,
    onToggleDone: () -> Unit,
    onToggleCollapse: () -> Unit,
    onOpen: () -> Unit,
    onPostpone: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val t = row.task
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clickable(onClick = onOpen)
            .padding(start = if (row.depth == 1) 40.dp else 4.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TaskCheck(done = false, onToggle = onToggleDone)
        // Tek satır: başlık, sağında ilerleme ve tarih; ayrıntı varsa altında soluk tek satır.
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t.title.ifBlank { "(Başlıksız)" },
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                if (t.repeat != null) {
                    Icon(RuzIcons.Repeat, contentDescription = "Tekrar eden", tint = colors.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                }
                if (progress in 1..99) {
                    Text(
                        "%$progress",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                }
                datesLabel(t.dates, today)?.let { label ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (overdue) colors.errorContainer else colors.surfaceContainerHigh,
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (overdue) colors.error else colors.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                if (overdue) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        onClick = onPostpone,
                        shape = RoundedCornerShape(8.dp),
                        color = colors.secondaryContainer,
                    ) {
                        Text(
                            "→ yarın",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSecondaryContainer,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            if (t.notes.isNotBlank()) {
                Text(
                    t.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (row.childCount > 0) {
            Row(
                Modifier.clickable(onClick = onToggleCollapse).padding(horizontal = 6.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (t.collapsed) {
                    Text(
                        "${row.childCount} görev",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                Icon(
                    if (t.collapsed) Icons.Filled.KeyboardArrowRight else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (t.collapsed) "Aç" else "Kapat",
                    tint = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DoneRow(t: RuzTask, onToggleDone: () -> Unit, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable(onClick = onOpen).padding(start = 4.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TaskCheck(done = true, onToggle = onToggleDone)
        Text(
            t.title,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            textDecoration = TextDecoration.LineThrough,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
