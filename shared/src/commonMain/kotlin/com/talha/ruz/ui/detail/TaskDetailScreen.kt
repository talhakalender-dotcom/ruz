package com.talha.ruz.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.talha.ruz.data.RuzLink
import com.talha.ruz.data.RuzList
import com.talha.ruz.data.RuzTask
import com.talha.ruz.data.progressOf
import com.talha.ruz.platform.PlatformBackHandler
import com.talha.ruz.ui.common.DateTimePickerDialog
import com.talha.ruz.ui.common.ReminderDialog
import com.talha.ruz.ui.common.RepeatDialog
import com.talha.ruz.ui.common.TaskCheck
import com.talha.ruz.ui.common.reminderLabel
import com.talha.ruz.ui.epochToLocal
import com.talha.ruz.ui.icons.RuzIcons
import com.talha.ruz.ui.isOverdue
import com.talha.ruz.ui.localNow
import com.talha.ruz.ui.nowMs
import com.talha.ruz.ui.pointLabel
import com.talha.ruz.ui.tasks.transparentField
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Detaydaki bir bağ: diğer görev ve bu görevin öncülü mü ardılı mı. */
data class LinkInfo(val link: RuzLink, val other: RuzTask, val otherIsPredecessor: Boolean)

/**
 * Görev detayı (tam ekran). Değişiklikler kendiliğinden kaydedilir.
 */
@Composable
fun TaskDetailScreen(
    task: RuzTask,
    lists: List<RuzList>,
    subtasks: List<RuzTask>,
    links: List<LinkInfo>,
    remindersSupported: Boolean,
    onBack: () -> Unit,
    onSave: (RuzTask) -> Unit,
    onDelete: () -> Unit,
    onToggleDone: () -> Unit,
    onMoveToList: (String) -> Unit,
    onAddSubtask: (String) -> Unit,
    onToggleSubtask: (RuzTask) -> Unit,
    onOpenTask: (RuzTask) -> Unit,
    onRemoveLink: (RuzLink) -> Unit,
    onPostpone: (days: Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val today = remember { localNow().date }

    var edit by remember(task.id) { mutableStateOf(task) }
    var editNotes by remember(task.id) { mutableStateOf(task.notes.isNotBlank()) }
    var pickStart by remember { mutableStateOf(false) }
    var pickDue by remember { mutableStateOf(false) }
    var pickRepeat by remember { mutableStateOf(false) }
    var pickReminder by remember { mutableStateOf(false) }
    var listMenu by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var newSub by remember(task.id) { mutableStateOf<String?>(null) }

    // Dışarıdan gelen değişiklikleri (tamamlandı, liste) al; düzenlenen alanlar korunur.
    // "Yarına at" tarihleri dışarıdan değiştirir; eski tarihler geri kaydedilmesin diye onlar da alınır.
    LaunchedEffect(task.done, task.listId, task.parentId, task.dates) {
        edit = edit.copy(done = task.done, listId = task.listId, parentId = task.parentId, dates = task.dates)
    }

    val latestTask by rememberUpdatedState(task)
    val latestSave by rememberUpdatedState(onSave)
    fun changed(a: RuzTask, b: RuzTask) =
        a.title != b.title || a.notes != b.notes || a.starred != b.starred || a.dates != b.dates ||
            a.reminderMinBefore != b.reminderMinBefore || a.repeat != b.repeat || a.progress != b.progress

    // Kendiliğinden kaydet (yazarken her harfte değil, biraz bekleyince).
    LaunchedEffect(edit) {
        if (!changed(edit, latestTask)) return@LaunchedEffect
        delay(400)
        latestSave(edit)
    }

    fun back() {
        if (changed(edit, latestTask)) latestSave(edit)
        onBack()
    }
    PlatformBackHandler(enabled = true) { back() }

    Surface(color = colors.surfaceContainerLow, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            Column(Modifier.fillMaxSize()) {
                // ---- üst çubuk ----
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri") }
                    Spacer(Modifier.weight(1f))
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Menü") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Sil") }, onClick = {
                                menu = false
                                onDelete()
                            })
                        }
                    }
                }

                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp),
                ) {
                    Column(Modifier.widthIn(max = 760.dp)) {
                        // ---- liste seçici ----
                        Box(Modifier.padding(start = 8.dp)) {
                            TextButton(onClick = { listMenu = true }) {
                                Text(
                                    (lists.firstOrNull { it.id == task.listId }?.name ?: "").uppercase(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.primary,
                                )
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = "Liste seç", tint = colors.primary)
                            }
                            DropdownMenu(expanded = listMenu, onDismissRequest = { listMenu = false }) {
                                lists.forEach { l ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                l.name,
                                                color = if (l.id == task.listId) colors.primary else colors.onSurface,
                                                fontWeight = if (l.id == task.listId) FontWeight.Bold else null,
                                            )
                                        },
                                        onClick = {
                                            listMenu = false
                                            if (l.id != task.listId || task.parentId != null) onMoveToList(l.id)
                                        },
                                    )
                                }
                            }
                        }

                        // ---- başlık ----
                        TextField(
                            value = edit.title,
                            onValueChange = { edit = edit.copy(title = it.replace("\n", " ")) },
                            placeholder = { Text("Başlık girin") },
                            textStyle = MaterialTheme.typography.headlineSmall.copy(
                                textDecoration = if (edit.done) TextDecoration.LineThrough else null,
                            ),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            colors = transparentField(),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        // ---- ayrıntı ----
                        if (editNotes) {
                            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(start = 12.dp)) {
                                Icon(RuzIcons.Notes, null, tint = colors.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
                                val focus = remember { FocusRequester() }
                                LaunchedEffect(Unit) { if (task.notes.isBlank()) runCatching { focus.requestFocus() } }
                                TextField(
                                    value = edit.notes,
                                    onValueChange = { edit = edit.copy(notes = it) },
                                    placeholder = { Text("Ayrıntı ekle") },
                                    textStyle = MaterialTheme.typography.bodyLarge,
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                    colors = transparentField(),
                                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                                )
                            }
                        } else {
                            OptionRow(RuzIcons.Notes, "Ayrıntı ekle") { editNotes = true }
                        }

                        // ---- son tarih ----
                        val d = edit.dates
                        if (d.dueAt != null) {
                            ValueRow(
                                RuzIcons.Target,
                                "Son tarih: " + pointLabel(d.dueAt!!, d.dueHasTime, today),
                                error = edit.isOverdue(nowMs()),
                                onClick = { pickDue = true },
                                onClear = { edit = edit.copy(dates = d.copy(dueAt = null, dueHasTime = false)) },
                            )
                        } else {
                            OptionRow(RuzIcons.Target, "Son tarih ekle") { pickDue = true }
                        }

                        // ---- tarih/saat ----
                        if (d.startAt != null) {
                            ValueRow(
                                RuzIcons.Clock,
                                pointLabel(d.startAt!!, d.startHasTime, today),
                                onClick = { pickStart = true },
                                onClear = { edit = edit.copy(dates = d.copy(startAt = null, startHasTime = false)) },
                            )
                        } else {
                            OptionRow(RuzIcons.Clock, "Tarih/saat ekle") { pickStart = true }
                        }

                        // ---- yarına at ----
                        if (!edit.done) {
                            Row(
                                Modifier.padding(start = 56.dp, top = 2.dp, bottom = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AssistChip(onClick = { onPostpone(1) }, label = { Text("→ Yarına at") })
                                AssistChip(onClick = { onPostpone(7) }, label = { Text("→ Haftaya at") })
                            }
                        }

                        // ---- ilerleme ----
                        if (!edit.done) {
                            val auto = task.parentId == null && subtasks.isNotEmpty()
                            val shown = if (auto) progressOf(edit, subtasks) else edit.progress
                            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp)) {
                                Text(
                                    "İlerleme: %$shown" + if (auto) " (alt görevlerden)" else "",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (shown > 0) colors.onSurface else colors.onSurfaceVariant,
                                )
                                if (!auto) {
                                    Slider(
                                        value = edit.progress.toFloat(),
                                        onValueChange = { edit = edit.copy(progress = (it / 10f).roundToInt() * 10) },
                                        valueRange = 0f..100f,
                                        steps = 9,
                                    )
                                }
                            }
                        }

                        // ---- tekrar ----
                        if (!d.isEmpty) {
                            val rule = edit.repeat
                            if (rule != null) {
                                ValueRow(RuzIcons.Repeat, rule.label(), onClick = { pickRepeat = true }, onClear = { edit = edit.copy(repeat = null) })
                            } else {
                                OptionRow(RuzIcons.Repeat, "Tekrarla") { pickRepeat = true }
                            }
                        }

                        // ---- hatırlatıcı ----
                        if (!d.isEmpty && remindersSupported) {
                            OptionRow(RuzIcons.Bell, "Hatırlatıcı: " + reminderLabel(edit.reminderMinBefore, d.firstHasTime), muted = false) {
                                pickReminder = true
                            }
                        }

                        // ---- alt görevler ----
                        if (task.parentId == null) {
                            subtasks.forEach { s ->
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onOpenTask(s) }.padding(start = 40.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TaskCheck(done = s.done, onToggle = { onToggleSubtask(s) }, small = true)
                                    Text(
                                        s.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (s.done) colors.onSurfaceVariant else colors.onSurface,
                                        textDecoration = if (s.done) TextDecoration.LineThrough else null,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            val sub = newSub
                            if (sub != null) {
                                val focus = remember { FocusRequester() }
                                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                                Row(Modifier.padding(start = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                                    TaskCheck(done = false, onToggle = {}, small = true)
                                    TextField(
                                        value = sub,
                                        onValueChange = { newSub = it.replace("\n", "") },
                                        placeholder = { Text("Alt görev") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.Sentences,
                                            imeAction = ImeAction.Done,
                                        ),
                                        keyboardActions = KeyboardActions(onDone = {
                                            if (sub.isNotBlank()) {
                                                onAddSubtask(sub.trim())
                                                newSub = ""
                                            } else {
                                                newSub = null
                                            }
                                        }),
                                        colors = transparentField(),
                                        modifier = Modifier.weight(1f).focusRequester(focus),
                                    )
                                    IconButton(onClick = {
                                        if (sub.isNotBlank()) onAddSubtask(sub.trim())
                                        newSub = null
                                    }) { Icon(Icons.Filled.Close, contentDescription = "Kapat") }
                                }
                            }
                            OptionRow(RuzIcons.Subtask, "Alt görev ekle") { newSub = "" }
                        }

                        // ---- bağlar ----
                        if (links.isNotEmpty()) {
                            Text(
                                "Bağlar",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
                            )
                            links.forEach { info ->
                                ValueRow(
                                    RuzIcons.Link,
                                    (if (info.otherIsPredecessor) "Şundan sonra: " else "Ardından: ") + info.other.title,
                                    onClick = { onOpenTask(info.other) },
                                    onClear = { onRemoveLink(info.link) },
                                )
                            }
                        }
                        Spacer(Modifier.heightIn(min = 96.dp))
                    }
                }
            }

            // ---- tamamlandı ----
            Box(Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
                if (edit.done) {
                    OutlinedButton(onClick = onToggleDone) { Text("Tamamlanmadı olarak işaretle") }
                } else {
                    Button(onClick = {
                        if (changed(edit, latestTask)) latestSave(edit)
                        onToggleDone()
                    }) { Text("Tamamlandı yap") }
                }
            }
        }
    }

    if (pickStart) {
        val d = edit.dates
        DateTimePickerDialog(
            initialMs = d.startAt,
            initialHasTime = d.startHasTime,
            allowTime = true,
            onConfirm = { ms, hasTime ->
                edit = edit.copy(dates = d.copy(startAt = ms, startHasTime = hasTime))
                pickStart = false
            },
            onDismiss = { pickStart = false },
            onClear = if (d.startAt != null) ({
                edit = edit.copy(dates = d.copy(startAt = null, startHasTime = false))
                pickStart = false
            }) else null,
        )
    }
    if (pickDue) {
        val d = edit.dates
        DateTimePickerDialog(
            initialMs = d.dueAt ?: d.startAt,
            initialHasTime = d.dueHasTime,
            allowTime = true,
            onConfirm = { ms, hasTime ->
                edit = edit.copy(dates = d.copy(dueAt = ms, dueHasTime = hasTime))
                pickDue = false
            },
            onDismiss = { pickDue = false },
            onClear = if (d.dueAt != null) ({
                edit = edit.copy(dates = d.copy(dueAt = null, dueHasTime = false))
                pickDue = false
            }) else null,
            defaultTime = LocalTime(17, 0),
        )
    }
    if (pickRepeat) {
        val anchor: LocalDate = edit.dates.firstAt?.let { epochToLocal(it).date } ?: today
        RepeatDialog(
            current = edit.repeat,
            anchor = anchor,
            onPick = {
                edit = edit.copy(repeat = it)
                pickRepeat = false
            },
            onDismiss = { pickRepeat = false },
        )
    }
    if (pickReminder) {
        ReminderDialog(
            current = edit.reminderMinBefore,
            hasTime = edit.dates.firstHasTime,
            onPick = {
                edit = edit.copy(reminderMinBefore = it)
                pickReminder = false
            },
            onDismiss = { pickReminder = false },
        )
    }
}

@Composable
private fun OptionRow(icon: ImageVector, text: String, muted: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(20.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = if (muted) colors.onSurfaceVariant else colors.onSurface)
    }
}

/** Değeri olan seçenek: simge + yuvarlak etiket (dokununca değiştir, X ile kaldır). */
@Composable
private fun ValueRow(icon: ImageVector, text: String, error: Boolean = false, onClick: () -> Unit, onClear: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        InputChip(
            selected = false,
            onClick = onClick,
            shape = RoundedCornerShape(8.dp),
            label = {
                Text(
                    text,
                    color = if (error) colors.error else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingIcon = {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Kaldır",
                    modifier = Modifier.size(18.dp).clickable(onClick = onClear),
                )
            },
        )
    }
}
