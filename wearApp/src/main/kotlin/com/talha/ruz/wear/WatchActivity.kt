package com.talha.ruz.wear

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.talha.ruz.agenda.AgendaEntry
import com.talha.ruz.agenda.WatchPaths
import com.talha.ruz.agenda.buildAgenda
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

/** Saatteki Ruz: geciken, bugünkü ve yakındaki görevler; dokununca tamamlanır, 🎤 Hızlı not ekler. */
class WatchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WatchApp(onVoice = { startActivity(Intent(this, VoiceNoteActivity::class.java)) })
        }
    }
}

/** Listedeki satır: gündem girdisi ve gecikmiş mi (kırmızı). */
private data class Line(val entry: AgendaEntry, val late: Boolean)

/** Bir bölüm: başlık ve satırlar. */
private data class Section(val title: String, val lines: List<Line>)

@Composable
private fun WatchApp(onVoice: () -> Unit) {
    val context = LocalContext.current
    val version by WatchStore.version.collectAsState()
    val tz = remember { TimeZone.currentSystemDefault() }
    val agenda = remember(version) { buildAgenda(WatchStore.load(context), System.currentTimeMillis(), tz) }
    val hasData = remember(version) { WatchStore.hasData(context) }
    val scope = rememberCoroutineScope()
    /** Dokunulup tamamlanmayı bekleyenler: 2,5 sn içinde tekrar dokunmak geri alır. */
    val pending = remember { mutableStateMapOf<String, Job>() }
    /** Basılı tutulan görev: altında "Yarına at / Haftaya at" açılır. */
    var actionsFor by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { WatchStore.pull(context) }

    fun toggle(id: String) {
        actionsFor = null
        val running = pending.remove(id)
        if (running != null) {
            running.cancel()
            return
        }
        pending[id] = scope.launch {
            delay(2_500)
            if (Phone.send(context, WatchPaths.DONE, id)) {
                WatchStore.removeLocal(context, id)
            } else {
                Toast.makeText(context, "Telefona ulaşılamadı", Toast.LENGTH_SHORT).show()
            }
            pending.remove(id)
        }
    }

    fun postpone(id: String, days: Int) {
        actionsFor = null
        scope.launch {
            val ok = Phone.send(context, WatchPaths.POSTPONE, "$id|$days")
            val msg = when {
                !ok -> "Telefona ulaşılamadı"
                days == 1 -> "Yarına alındı"
                else -> "Haftaya alındı"
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    // Gecikenler Bugün'ün başında kırmızı; tarihleri değişmez.
    val sections = listOf(
        Section("Bugün", agenda.overdue.map { Line(it, true) } + agenda.today.map { Line(it, false) }),
        Section("Yakında", agenda.upcoming.map { Line(it, false) }),
    ).filter { it.lines.isNotEmpty() }

    MaterialTheme {
        AppScaffold {
            val listState = rememberTransformingLazyColumnState()
            ScreenScaffold(
                scrollState = listState,
                edgeButton = {
                    EdgeButton(onClick = onVoice) {
                        Icon(painterResource(R.drawable.ic_mic), contentDescription = "Sesle Hızlı not")
                    }
                },
            ) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader {
                            Image(painterResource(R.drawable.ic_logo), contentDescription = "Ruz", modifier = Modifier.size(26.dp))
                        }
                    }
                    if (!hasData || sections.isEmpty()) {
                        item {
                            Text(
                                if (!hasData) "Telefondaki Ruz'u bir kez aç; görevler buraya gelsin." else "Tarihli açık görev yok.",
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            )
                        }
                    }
                    sections.forEach { section ->
                        item { ListHeader { Text(section.title) } }
                        section.lines.forEach { line ->
                            val e = line.entry
                            item(key = section.title + e.task.id) {
                                TaskButton(
                                    line = line,
                                    pending = e.task.id in pending,
                                    onClick = { toggle(e.task.id) },
                                    onLongClick = { actionsFor = if (actionsFor == e.task.id) null else e.task.id },
                                )
                            }
                            if (actionsFor == e.task.id) {
                                item(key = section.title + e.task.id + "+1") {
                                    Button(
                                        onClick = { postpone(e.task.id, 1) },
                                        colors = ButtonDefaults.filledVariantButtonColors(),
                                        modifier = Modifier.fillMaxWidth().height(40.dp),
                                        label = { Text("→ Yarına at", maxLines = 1) },
                                    )
                                }
                                item(key = section.title + e.task.id + "+7") {
                                    Button(
                                        onClick = { postpone(e.task.id, 7) },
                                        colors = ButtonDefaults.filledVariantButtonColors(),
                                        modifier = Modifier.fillMaxWidth().height(40.dp),
                                        label = { Text("→ Haftaya at", maxLines = 1) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tek satırlık görev düğmesi: solda başlık, sağda kısa etiket ("14:00", "2 gün gecikti").
 * Dokun: 2,5 sn sonra tamamlanır (tekrar dokunmak geri alır). Basılı tut: ileri alma seçenekleri.
 */
@Composable
private fun TaskButton(line: Line, pending: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val e = line.entry
    val error = MaterialTheme.colorScheme.error
    Button(
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = "İleri al",
        modifier = Modifier.fillMaxWidth().height(44.dp),
        colors = if (pending) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
        label = {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    e.task.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (pending) TextDecoration.LineThrough else null,
                    color = if (line.late && !pending) error else Color.Unspecified,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f),
                )
                val sub = if (pending) "✓ geri al" else e.label
                if (sub.isNotEmpty()) {
                    Text(
                        sub,
                        maxLines = 1,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (line.late && !pending) error else Color.Unspecified,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        },
    )
}
