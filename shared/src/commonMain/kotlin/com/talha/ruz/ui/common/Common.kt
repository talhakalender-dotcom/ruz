package com.talha.ruz.ui.common

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.talha.ruz.recur.Freq
import com.talha.ruz.recur.Recurrence
import com.talha.ruz.remind.ReminderDefaults
import com.talha.ruz.ui.epochToLocal
import com.talha.ruz.ui.hhmm
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Yuvarlak tik (Google Görevler gibi): boşken halka, tamamlanınca dolu mavi daire ve ✓. */
@Composable
fun TaskCheck(done: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, small: Boolean = false) {
    val c = MaterialTheme.colorScheme
    val d = if (small) 18.dp else 20.dp
    Box(
        modifier
            .size(40.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        if (done) {
            Box(Modifier.size(d).border(0.dp, Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, contentDescription = "Tamamlandı", tint = c.primary, modifier = Modifier.size(d))
            }
        } else {
            Box(Modifier.size(d).border(2.dp, c.onSurfaceVariant, CircleShape))
        }
    }
}

/**
 * Tarih (ve isteğe bağlı saat) seçici. Saatsiz tarih o günün yerel gece yarısı olarak döner.
 * [onClear] verilirse "Kaldır" düğmesi çıkar.
 */
@Composable
fun DateTimePickerDialog(
    initialMs: Long?,
    initialHasTime: Boolean,
    allowTime: Boolean,
    onConfirm: (ms: Long, hasTime: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onClear: (() -> Unit)? = null,
    defaultTime: LocalTime = LocalTime(9, 0),
) {
    val tz = remember { TimeZone.currentSystemDefault() }
    val initial = initialMs?.let { epochToLocal(it) }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = (initial?.date ?: com.talha.ruz.ui.localNow().date)
            .atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds(),
    )
    var time by remember { mutableStateOf(if (initialHasTime) initial?.time else null) }
    var pickTime by remember { mutableStateOf(false) }

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val date = state.selectedDateMillis?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date }
                if (date != null) {
                    val t = time
                    val ms = if (t != null) LocalDateTime(date, t).toInstant(tz).toEpochMilliseconds()
                    else date.atStartOfDayIn(tz).toEpochMilliseconds()
                    onConfirm(ms, t != null)
                } else {
                    onDismiss()
                }
            }) { Text("Tamam") }
        },
        dismissButton = {
            Row {
                if (onClear != null) TextButton(onClick = onClear) { Text("Kaldır") }
                TextButton(onClick = onDismiss) { Text("İptal") }
            }
        },
    ) {
        // DatePickerDialog içeriği üst üste dizer; alt alta olsun diye sütun.
        Column(Modifier.verticalScroll(rememberScrollState())) {
        DatePicker(state = state, title = null, showModeToggle = false)
        if (allowTime) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Saat", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                val t = time
                if (t == null) {
                    TextButton(onClick = { pickTime = true }) { Text("Saat ekle") }
                } else {
                    TextButton(onClick = { pickTime = true }) { Text(hhmm(t)) }
                    TextButton(onClick = { time = null }) { Text("Saatsiz") }
                }
            }
        }
        }
    }

    if (pickTime) {
        val ts = rememberTimePickerState(
            initialHour = (time ?: defaultTime).hour,
            initialMinute = (time ?: defaultTime).minute,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { pickTime = false },
            confirmButton = {
                TextButton(onClick = {
                    time = LocalTime(ts.hour, ts.minute)
                    pickTime = false
                }) { Text("Tamam") }
            },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text("İptal") } },
            text = { TimePicker(state = ts) },
        )
    }
}

/** Liste adı penceresi (yeni liste / yeniden adlandır). */
@Composable
fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text("Ad girin") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim()) }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } },
    )
}

/** Hatırlatma seçenekleri: dakika (null = varsayılan, -1 = kapalı). */
val ReminderChoices: List<Pair<Int?, String>> = listOf(
    null to "Varsayılan",
    0 to "Tam zamanında",
    5 to "5 dk önce",
    15 to "15 dk önce",
    30 to "30 dk önce",
    60 to "1 saat önce",
    1440 to "1 gün önce",
    ReminderDefaults.OFF to "Kapalı",
)

fun reminderLabel(min: Int?, hasTime: Boolean): String = when (min) {
    null -> if (hasTime) "15 dk önce" else "O sabah 09:00"
    ReminderDefaults.OFF -> "Kapalı"
    else -> ReminderChoices.firstOrNull { it.first == min }?.second ?: "$min dk önce"
}

@Composable
fun ReminderDialog(current: Int?, hasTime: Boolean, onPick: (Int?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hatırlatıcı") },
        text = {
            Column {
                ReminderChoices.forEach { (v, label) ->
                    val text = if (v == null) "Varsayılan (${reminderLabel(null, hasTime)})" else label
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(v) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text,
                            color = if (v == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}

/**
 * Tekrar penceresi: sıklık (gün/hafta/ay/yıl), aralık ve haftalıkta günler.
 * Aylık ve yıllık tekrar, görevin tarihinin gününe göre olur.
 */
@Composable
fun RepeatDialog(current: Recurrence?, anchor: LocalDate, onPick: (Recurrence?) -> Unit, onDismiss: () -> Unit) {
    var freq by remember { mutableStateOf(current?.freq ?: Freq.Weekly) }
    var interval by remember { mutableStateOf(current?.interval ?: 1) }
    var days by remember { mutableStateOf(current?.weekdays?.ifEmpty { null } ?: setOf(anchor.dayOfWeek.isoDayNumber)) }
    val names = listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz")
    fun build(): Recurrence = when (freq) {
        Freq.Daily -> Recurrence(Freq.Daily, interval)
        Freq.Weekly -> Recurrence(Freq.Weekly, interval, weekdays = days)
        Freq.Monthly -> Recurrence(Freq.Monthly, interval, monthDay = anchor.day)
        Freq.Yearly -> Recurrence(Freq.Yearly, interval, monthDay = anchor.day, month = anchor.month.ordinal + 1)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tekrarla") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Freq.Daily to "Gün", Freq.Weekly to "Hafta", Freq.Monthly to "Ay", Freq.Yearly to "Yıl").forEach { (f, l) ->
                        FilterChip(selected = freq == f, onClick = { freq = f }, label = { Text(l) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Her")
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { if (interval > 1) interval-- }) { Text("−") }
                    Text("$interval", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { if (interval < 30) interval++ }) { Text("+") }
                    Text(
                        when (freq) {
                            Freq.Daily -> "günde bir"
                            Freq.Weekly -> "haftada bir"
                            Freq.Monthly -> "ayda bir"
                            Freq.Yearly -> "yılda bir"
                        },
                    )
                }
                if (freq == Freq.Weekly) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        names.forEachIndexed { i, n ->
                            val d = i + 1
                            val on = d in days
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .border(1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                    .clickable { days = if (on && days.size > 1) days - d else days + d },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    n.take(2),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Text(build().label(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onPick(build()) }) { Text("Tamam") } },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onPick(null) }) { Text("Tekrarı kaldır") }
                TextButton(onClick = onDismiss) { Text("İptal") }
            }
        },
    )
}
