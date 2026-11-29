package com.talha.ruz.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.talha.ruz.data.RuzList
import com.talha.ruz.platform.rememberSpeechInput
import com.talha.ruz.tasks.TaskDates
import com.talha.ruz.ui.common.DateTimePickerDialog
import com.talha.ruz.ui.icons.RuzIcons
import com.talha.ruz.ui.pointLabel
import kotlinx.datetime.LocalDate

/** Yeni görevin alanları. */
data class NewTask(val listId: String, val title: String, val notes: String, val starred: Boolean, val dates: TaskDates)

/**
 * Alttan açılan "Yeni görev" paneli (Google Görevler gibi): başlık, ayrıntı, tarih/saat, son tarih, yıldız, 🎤.
 * [lists] birden çoksa (Gantt sekmesinden açıldıysa) liste seçilir.
 */
@Composable
fun NewTaskSheet(
    lists: List<RuzList>,
    initialListId: String,
    chooseList: Boolean,
    today: LocalDate,
    onSave: (NewTask) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var listId by remember { mutableStateOf(initialListId) }
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var showNotes by remember { mutableStateOf(false) }
    var starred by remember { mutableStateOf(false) }
    var dates by remember { mutableStateOf(TaskDates()) }
    var pickStart by remember { mutableStateOf(false) }
    var pickDue by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val speech = rememberSpeechInput { text -> title = if (title.isBlank()) text else "$title $text" }
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun save() {
        if (title.isBlank()) return
        onSave(NewTask(listId, title.trim(), notes.trim(), starred, dates))
    }

    // Tarih seçici açıkken panel gizlenir (seçici panelin arkasında kalmasın); yazılanlar korunur.
    if (!pickStart && !pickDue) ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp).imePadding()) {
            if (chooseList && lists.size > 1) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    lists.forEach { l ->
                        FilterChip(selected = l.id == listId, onClick = { listId = l.id }, label = { Text(l.name) })
                    }
                }
            }
            TextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text("Yeni görev") },
                singleLine = false,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                colors = transparentField(),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            if (showNotes) {
                TextField(
                    value = notes,
                    onValueChange = { notes = it },
                    placeholder = { Text("Ayrıntı ekle") },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    colors = transparentField(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (!dates.isEmpty) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
                    dates.startAt?.let { s ->
                        InputChip(
                            selected = false,
                            onClick = { pickStart = true },
                            label = { Text(pointLabel(s, dates.startHasTime, today)) },
                            leadingIcon = { Icon(RuzIcons.Clock, null, Modifier.size(16.dp)) },
                        )
                    }
                    dates.dueAt?.let { d ->
                        InputChip(
                            selected = false,
                            onClick = { pickDue = true },
                            label = { Text("Son: " + pointLabel(d, dates.dueHasTime, today)) },
                            leadingIcon = { Icon(RuzIcons.Target, null, Modifier.size(16.dp)) },
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showNotes = !showNotes }) {
                    Icon(RuzIcons.Notes, contentDescription = "Ayrıntı ekle", tint = colors.onSurfaceVariant)
                }
                IconButton(onClick = { pickStart = true }) {
                    Icon(RuzIcons.Clock, contentDescription = "Tarih/saat ekle", tint = colors.onSurfaceVariant)
                }
                IconButton(onClick = { pickDue = true }) {
                    Icon(RuzIcons.Target, contentDescription = "Son tarih ekle", tint = colors.onSurfaceVariant)
                }
                IconButton(onClick = { starred = !starred }) {
                    if (starred) Icon(Icons.Filled.Star, contentDescription = "Yıldızı kaldır", tint = colors.primary)
                    else Icon(RuzIcons.StarBorder, contentDescription = "Yıldızla", tint = colors.onSurfaceVariant)
                }
                if (speech != null) {
                    IconButton(onClick = speech) {
                        Icon(RuzIcons.Mic, contentDescription = "Sesle yaz", tint = colors.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { save() }, enabled = title.isNotBlank()) { Text("Kaydet") }
            }
        }
    }

    if (pickStart) {
        DateTimePickerDialog(
            initialMs = dates.startAt,
            initialHasTime = dates.startHasTime,
            allowTime = true,
            onConfirm = { ms, hasTime ->
                dates = dates.copy(startAt = ms, startHasTime = hasTime)
                pickStart = false
            },
            onDismiss = { pickStart = false },
            onClear = if (dates.startAt != null) ({
                dates = dates.copy(startAt = null, startHasTime = false)
                pickStart = false
            }) else null,
        )
    }
    if (pickDue) {
        DateTimePickerDialog(
            initialMs = dates.dueAt ?: dates.startAt,
            initialHasTime = dates.dueHasTime,
            allowTime = true,
            onConfirm = { ms, hasTime ->
                dates = dates.copy(dueAt = ms, dueHasTime = hasTime)
                pickDue = false
            },
            onDismiss = { pickDue = false },
            onClear = if (dates.dueAt != null) ({
                dates = dates.copy(dueAt = null, dueHasTime = false)
                pickDue = false
            }) else null,
            defaultTime = kotlinx.datetime.LocalTime(17, 0),
        )
    }
}

@Composable
internal fun transparentField() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
)
