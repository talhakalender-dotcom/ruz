package com.talha.ruz.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.talha.ruz.data.Backup
import com.talha.ruz.data.BackupSummary
import com.talha.ruz.data.RuzList
import com.talha.ruz.data.Snapshot
import com.talha.ruz.platform.rememberBackupFiles
import com.talha.ruz.ui.search.SearchScreen
import com.talha.ruz.data.RuzTask
import com.talha.ruz.data.planChange
import com.talha.ruz.gantt.DragHandle
import com.talha.ruz.gantt.SchedLink
import com.talha.ruz.gantt.Scheduler
import com.talha.ruz.gantt.Span
import com.talha.ruz.platform.RuzDeps
import com.talha.ruz.tasks.TaskDates
import com.talha.ruz.tasks.withSpan
import com.talha.ruz.ui.common.NameDialog
import com.talha.ruz.ui.detail.LinkInfo
import com.talha.ruz.ui.detail.TaskDetailScreen
import com.talha.ruz.ui.gantt.GanttChart
import com.talha.ruz.ui.icons.RuzIcons
import com.talha.ruz.ui.tasks.NewTaskSheet
import com.talha.ruz.ui.tasks.TaskListPage
import com.talha.ruz.ui.theme.RuzTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

private const val GANTT = "__gantt__"

/** Uygulamanın tek sayfası: üstte sekmeler (Gantt, Hızlı notlar, listeler), altta seçili sekme. */
@Composable
fun RuzApp(deps: RuzDeps, launchAction: LaunchAction? = null) {
    RuzTheme {
        MainScreen(deps, launchAction)
    }
}

@Composable
private fun MainScreen(deps: RuzDeps, launchAction: LaunchAction?) {
    val repo = deps.repository
    val scope = rememberCoroutineScope()
    val tz = remember { TimeZone.currentSystemDefault() }
    val lists by repo.lists.collectAsState(emptyList())
    val tasks by repo.tasks.collectAsState(emptyList())
    val links by repo.links.collectAsState(emptyList())
    val now = rememberNow()
    val snackbar = remember { SnackbarHostState() }

    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    /** Alt görevin detayından geri dönülecek üst görev. */
    var detailBack by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var newList by remember { mutableStateOf(false) }
    var renameList by remember { mutableStateOf<RuzList?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var mainMenu by remember { mutableStateOf(false) }
    /** Açılan yedek dosyası: onay bekliyor. */
    var restore by remember { mutableStateOf<Pair<Snapshot, BackupSummary>?>(null) }

    LaunchedEffect(Unit) {
        val quick = repo.ensureQuickList()
        if (selected == null) selected = quick
    }
    LaunchedEffect(launchAction) {
        val a = launchAction ?: return@LaunchedEffect
        when (a.kind) {
            LaunchAction.CAPTURE -> {
                detailId = null
                selected = repo.ensureQuickList()
                adding = true
            }
            LaunchAction.OPEN_TASK -> detailId = a.taskId
        }
    }

    val quickId = lists.firstOrNull { it.isQuick }?.id
    // Seçili liste silindiyse Hızlı notlar'a dön.
    val current = selected?.takeIf { it == GANTT || lists.any { l -> l.id == it } } ?: quickId

    fun notify(message: String, undo: (suspend () -> Unit)? = null) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(message, actionLabel = if (undo != null) "Geri al" else null, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed && undo != null) undo()
        }
    }

    val backupFiles = rememberBackupFiles(
        onSaved = { ok -> notify(if (ok) "Yedek kaydedildi" else "Yedek kaydedilemedi") },
        onOpened = { text ->
            val decoded = text?.let { Backup.decode(it) }
            if (decoded == null) notify("Bu dosya bir Ruz yedeği değil") else restore = decoded
        },
    )

    fun toggleDone(t: RuzTask) {
        scope.launch {
            val next = repo.setDone(t.id, !t.done)
            if (!t.done) {
                notify("Tamamlandı") {
                    next?.let { repo.deleteTask(it) }
                    repo.setDone(t.id, false)
                    if (next != null) repo.saveTask(t)
                }
            }
        }
    }

    fun deleteTask(t: RuzTask) {
        scope.launch {
            repo.deleteTask(t.id)
            notify("Görev silindi") { repo.restoreTask(t.id) }
        }
    }

    /** Gantt'ta çubuk sürüklendi: tarihleri yaz, ardılları kaydır. Elle taşınan bağlı görevin bağı kalkar. */
    fun reschedule(t: RuzTask, span: Span, handle: DragHandle) {
        val newDates = t.dates.withSpan(span, handle, tz)
        scope.launch {
            // Güncel görev ve bağlar (ekrandaki kopya eski kalmış olabilir).
            val tasks = repo.tasks.first()
            val links = repo.links.first()
            val incoming = if (handle != DragHandle.End) links.filter { it.successorId == t.id } else emptyList()
            val change = planChange(tasks, links, mapOf(t.id to newDates), tz, removeLinks = incoming)
            change.removeLinks.forEach { repo.deleteLink(it.id) }
            repo.setDates(change.dates)
            val moved = change.dates.size - 1
            val msg = buildString {
                append("Tarih değişti")
                if (moved > 0) append(" · $moved bağlı görev kaydı")
                if (incoming.isNotEmpty()) append(" · bağ kalktı")
            }
            notify(msg) {
                repo.setDates(change.previous)
                change.removeLinks.forEach { repo.addLink(it.predecessorId, it.successorId) }
            }
        }
    }

    /** "Yarına at" / "Haftaya at": tarih ileri alınır (süre korunur, bağlı ardıllar kayar); "Geri al" eski tarihleri yazar. */
    fun postpone(t: RuzTask, days: Int = 1) {
        scope.launch {
            val previous = repo.postpone(t.id, days)
            if (previous.isEmpty()) return@launch
            val moved = previous.size - 1
            val msg = buildString {
                append(if (days == 1) "Yarına alındı" else "$days gün sonraya alındı")
                if (moved > 0) append(" · $moved bağlı görev kaydı")
            }
            notify(msg) { repo.setDates(previous) }
        }
    }

    /** Gantt'ta tarihsiz görevin satırında bir güne (ya da saate) basılı tutuldu: o tarih verilir. */
    fun place(t: RuzTask, startMs: Long, hasTime: Boolean) {
        val previous = t.dates
        scope.launch {
            repo.setDates(mapOf(t.id to TaskDates(startAt = startMs, startHasTime = hasTime)))
            notify("Tarih verildi") { repo.setDates(mapOf(t.id to previous)) }
        }
    }

    /** Gantt'ta çubuk başka çubuğun üstüne bırakıldı: [after] bitince [t] başlar. */
    fun link(t: RuzTask, after: RuzTask) {
        scope.launch {
            val tasks = repo.tasks.first()
            val links = repo.links.first()
            val sched = links.map { SchedLink(it.predecessorId, it.successorId) }
            if (Scheduler.createsCycle(sched, after.id, t.id)) {
                notify("Bu bağ döngü oluşturur, kurulmadı.")
                return@launch
            }
            val change = planChange(tasks, links, emptyMap(), tz, addLink = after.id to t.id)
            val linkId = repo.addLink(after.id, t.id)
            repo.setDates(change.dates)
            notify("${t.title}, ${after.title} bitince başlar") {
                repo.deleteLink(linkId)
                repo.setDates(change.previous)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
                ) {
                    // Uygulama adı yazılmaz, yalnızca simgesi. Sağda arama ve menü (yedek).
                    Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                        Image(RuzIcons.Logo, contentDescription = "Ruz", modifier = Modifier.padding(vertical = 6.dp).size(34.dp))
                        Row(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)) {
                            IconButton(onClick = { searching = true }) { Icon(Icons.Filled.Search, contentDescription = "Ara") }
                            if (backupFiles != null) {
                                Box {
                                    IconButton(onClick = { mainMenu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Menü") }
                                    DropdownMenu(expanded = mainMenu, onDismissRequest = { mainMenu = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Yedekle") },
                                            onClick = {
                                                mainMenu = false
                                                scope.launch {
                                                    val text = Backup.encode(repo.exportAll(), nowMs())
                                                    backupFiles.save("ruz-yedek-${now.date}.json", text)
                                                }
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Geri yükle") },
                                            onClick = {
                                                mainMenu = false
                                                backupFiles.open()
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (deps.isPreview) {
                        Text(
                            "Deneme sürümü · örnek veriler · sayfa yenilenince sıfırlanır",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Tabs(
                        lists = lists,
                        tasks = tasks,
                        selected = current,
                        onSelect = { selected = it },
                        onNewList = { newList = true },
                    )
                }
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { adding = true },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = RoundedCornerShape(16.dp),
                ) { Icon(Icons.Filled.Add, contentDescription = "Yeni görev") }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                if (lists.isNotEmpty() && current != null) {
                    // Sekmeler sağa-sola çekilerek de değişir. Gantt'ın içi zamanı kaydırır; orada yalnızca kenar boşlukları.
                    val keys = listOf(GANTT) + lists.map { it.id }
                    val target = keys.indexOf(current).coerceAtLeast(0)
                    val pager = rememberPagerState(initialPage = target) { keys.size }
                    val latestKeys by rememberUpdatedState(keys)
                    // Her kaydırma bitince (parmakla ya da yarıda kesilen geçişle) seçili sekme durulan sayfaya eşitlenir.
                    LaunchedEffect(pager) {
                        snapshotFlow { pager.isScrollInProgress }.collect { moving ->
                            if (!moving) latestKeys.getOrNull(pager.currentPage)?.let { selected = it }
                        }
                    }
                    LaunchedEffect(target) {
                        if (pager.currentPage != target) pager.animateScrollToPage(target)
                    }
                    HorizontalPager(
                        state = pager,
                        modifier = Modifier.fillMaxSize(),
                        key = { keys.getOrNull(it) ?: it },
                    ) { page ->
                        val key = keys.getOrNull(page)
                        if (key == GANTT) {
                            GanttChart(
                                lists = lists,
                                tasks = tasks,
                                links = links,
                                now = now,
                                onOpen = { detailId = it.id },
                                onReschedule = { t, span, h -> reschedule(t, span, h) },
                                onLink = { t, after -> link(t, after) },
                                onPlace = { t, at, timed -> place(t, at, timed) },
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            val list = lists.firstOrNull { it.id == key }
                            if (list != null) {
                                TaskListPage(
                                    list = list,
                                    tasks = tasks.filter { it.listId == list.id },
                                    today = now.date,
                                    onToggleDone = ::toggleDone,
                                    onToggleCollapse = { t -> scope.launch { repo.setCollapsed(t.id, !t.collapsed) } },
                                    onOpen = { detailId = it.id },
                                    onMove = { id, move -> scope.launch { repo.moveTask(id, list.id, move) } },
                                    onSortByDate = { byDate -> scope.launch { repo.setSortByDate(list.id, byDate) } },
                                    onRename = { renameList = list },
                                    onDelete = {
                                        scope.launch {
                                            repo.deleteList(list.id)
                                            selected = quickId
                                            notify("\"${list.name}\" listesi silindi") {
                                                repo.restoreList(list.id)
                                                selected = list.id
                                            }
                                        }
                                    },
                                    onClearCompleted = {
                                        scope.launch {
                                            val ids = repo.clearCompleted(list.id)
                                            notify("${ids.size} tamamlanan görev silindi") { repo.restoreTasks(ids) }
                                        }
                                    },
                                    onPostpone = { postpone(it) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---- arama (tam ekran; görev detayı üstünde açılır, geri gelince arama durur) ----
        if (searching) {
            SearchScreen(
                lists = lists,
                tasks = tasks,
                today = now.date,
                onOpen = { detailId = it.id },
                onClose = { searching = false },
            )
        }

        // ---- görev detayı (tam ekran) ----
        val detail = detailId?.let { id -> tasks.firstOrNull { it.id == id } }
        if (detailId != null && detail == null && tasks.isNotEmpty()) {
            // Görev silindi ya da bulunamadı.
            LaunchedEffect(detailId) { detailId = null }
        }
        if (detail != null) {
            val byId = tasks.associateBy { it.id }
            val infos = links.mapNotNull { l ->
                when (detail.id) {
                    l.successorId -> byId[l.predecessorId]?.let { LinkInfo(l, it, otherIsPredecessor = true) }
                    l.predecessorId -> byId[l.successorId]?.let { LinkInfo(l, it, otherIsPredecessor = false) }
                    else -> null
                }
            }
            TaskDetailScreen(
                task = detail,
                lists = lists,
                subtasks = tasks.filter { it.parentId == detail.id }.sortedWith(compareBy({ it.done }, { it.order })),
                links = infos,
                remindersSupported = deps.platform.remindersSupported,
                onBack = {
                    detailId = detailBack
                    detailBack = null
                },
                onSave = { t -> scope.launch { repo.saveTask(t) } },
                onDelete = {
                    detailId = null
                    deleteTask(detail)
                },
                onToggleDone = {
                    val wasDone = detail.done
                    toggleDone(detail)
                    if (!wasDone) detailId = null
                },
                onMoveToList = { listId ->
                    scope.launch {
                        repo.moveToList(detail.id, listId)
                        val name = lists.firstOrNull { it.id == listId }?.name ?: ""
                        notify("\"$name\" listesine taşındı")
                    }
                },
                onAddSubtask = { title -> scope.launch { repo.addTask(detail.listId, title, parentId = detail.id) } },
                onPostpone = { days -> postpone(detail, days) },
                onToggleSubtask = ::toggleDone,
                onOpenTask = {
                    detailBack = detail.id
                    detailId = it.id
                },
                onRemoveLink = { l ->
                    scope.launch {
                        repo.deleteLink(l.id)
                        notify("Bağ kaldırıldı") { repo.addLink(l.predecessorId, l.successorId) }
                    }
                },
            )
        }
    }

    if (adding) {
        val target = current?.takeIf { it != GANTT } ?: lists.firstOrNull { !it.isQuick }?.id ?: quickId
        if (target != null) {
            NewTaskSheet(
                lists = lists,
                initialListId = target,
                chooseList = current == GANTT,
                today = now.date,
                onSave = { n ->
                    adding = false
                    scope.launch {
                        repo.addTask(n.listId, n.title, notes = n.notes, dates = n.dates)
                        if (current == GANTT && n.dates.isEmpty) {
                            val name = lists.firstOrNull { it.id == n.listId }?.name ?: ""
                            notify("\"$name\" listesine eklendi (Gantt'ta satırına basılı tutarak tarih verebilirsin)")
                        }
                    }
                },
                onDismiss = { adding = false },
            )
        } else {
            adding = false
        }
    }

    restore?.let { (data, info) ->
        val at = epochToLocal(info.createdAt)
        AlertDialog(
            onDismissRequest = { restore = null },
            title = { Text("Yedekten geri yükle") },
            text = {
                Text(
                    "Yedek: ${longDayLabel(at.date)} ${hhmm(at.time)}\n" +
                        "${info.lists} liste, ${info.tasks} görev.\n\n" +
                        "Şu anki listelerin ve görevlerin yerine yedektekiler gelir.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    restore = null
                    scope.launch {
                        val before = repo.exportAll()
                        repo.replaceAll(data)
                        selected = repo.ensureQuickList()
                        notify("Yedek geri yüklendi") { repo.replaceAll(before) }
                    }
                }) { Text("Geri yükle") }
            },
            dismissButton = { TextButton(onClick = { restore = null }) { Text("Vazgeç") } },
        )
    }

    if (newList) {
        NameDialog(
            title = "Yeni liste",
            initial = "",
            confirmLabel = "Oluştur",
            onConfirm = { name ->
                newList = false
                scope.launch { selected = repo.addList(name) }
            },
            onDismiss = { newList = false },
        )
    }
    renameList?.let { l ->
        NameDialog(
            title = "Listeyi yeniden adlandır",
            initial = l.name,
            confirmLabel = "Kaydet",
            onConfirm = { name ->
                renameList = null
                scope.launch { repo.renameList(l.id, name) }
            },
            onDismiss = { renameList = null },
        )
    }
}

/** Üstteki sekmeler: GANTT, listeler (açık görev sayısıyla), + Yeni liste. */
@Composable
private fun Tabs(
    lists: List<RuzList>,
    tasks: List<RuzTask>,
    selected: String?,
    onSelect: (String) -> Unit,
    onNewList: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val keys = listOf(GANTT) + lists.map { it.id }
    val index = keys.indexOf(selected).coerceAtLeast(0)
    val openCount = tasks.filter { !it.done }.groupingBy { it.listId }.eachCount()
    PrimaryScrollableTabRow(
        selectedTabIndex = index,
        containerColor = colors.background,
        edgePadding = 8.dp,
        divider = {},
    ) {
        Tab(
            selected = index == 0,
            onClick = { onSelect(GANTT) },
            selectedContentColor = colors.primary,
            unselectedContentColor = colors.onSurfaceVariant,
            text = { Text("GANTT", fontWeight = FontWeight.Medium) },
        )
        lists.forEachIndexed { i, l ->
            Tab(
                selected = index == i + 1,
                onClick = { onSelect(l.id) },
                selectedContentColor = colors.primary,
                unselectedContentColor = colors.onSurfaceVariant,
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(l.name.uppercase(), fontWeight = FontWeight.Medium, maxLines = 1)
                        val n = openCount[l.id] ?: 0
                        if (n > 0) {
                            Spacer(Modifier.width(6.dp))
                            Surface(shape = RoundedCornerShape(10.dp), color = colors.surfaceContainerHighest) {
                                Text(
                                    "$n",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                },
            )
        }
        Tab(
            selected = false,
            onClick = onNewList,
            unselectedContentColor = colors.primary,
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("YENİ LİSTE", fontWeight = FontWeight.Medium)
                }
            },
        )
    }
    HorizontalDivider(color = colors.outlineVariant)
}
