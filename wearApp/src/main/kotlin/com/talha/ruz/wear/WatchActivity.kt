package com.talha.ruz.wear

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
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

/** Bir bölüm: başlık, satırlar, gecikmiş mi. */
private data class Section(val title: String, val entries: List<AgendaEntry>, val late: Boolean = false)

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

    LaunchedEffect(Unit) { WatchStore.pull(context) }

    fun toggle(id: String) {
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

    val sections = listOf(
        Section("Gecikti", agenda.overdue, late = true),
        Section("Bugün", agenda.today),
        Section("Yakında", agenda.upcoming),
    ).filter { it.entries.isNotEmpty() }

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
                        item {
                            ListHeader {
                                Text(
                                    section.title,
                                    color = if (section.late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        section.entries.forEach { e ->
                            item(key = section.title + e.task.id) {
                                val isPending = e.task.id in pending
                                Button(
                                    onClick = { toggle(e.task.id) },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = if (isPending) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
                                    secondaryLabel = {
                                        val sub = if (isPending) "✓ tamamlanıyor · geri al" else e.label
                                        if (sub.isNotEmpty()) {
                                            Text(
                                                sub,
                                                maxLines = 1,
                                                color = if (section.late && !isPending) MaterialTheme.colorScheme.error else Color.Unspecified,
                                            )
                                        }
                                    },
                                    label = {
                                        Text(
                                            e.task.title,
                                            maxLines = 2,
                                            textDecoration = if (isPending) TextDecoration.LineThrough else null,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
