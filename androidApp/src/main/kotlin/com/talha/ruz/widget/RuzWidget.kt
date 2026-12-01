package com.talha.ruz.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.Text
import com.talha.ruz.R
import com.talha.ruz.agenda.AgendaEntry
import com.talha.ruz.agenda.AgendaTask
import com.talha.ruz.agenda.buildAgenda
import com.talha.ruz.data.RuzTask
import com.talha.ruz.platform.RuzAndroid
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone

/** Widget'taki satır: görev ve sağındaki kısa etiket. */
private data class WidgetEntry(val task: RuzTask, val label: String)

/** Widget'ın gösterdiği anlık durum. */
private data class WidgetState(
    val overdue: List<WidgetEntry>,
    val today: List<WidgetEntry>,
    val upcoming: List<WidgetEntry>,
)

/** Saatle aynı gündem kuralları (core: buildAgenda); gecikenler Bugün'ün başında, tarihleri değişmez. */
private fun buildState(tasks: List<RuzTask>): WidgetState {
    val open = tasks.filter { !it.done && it.hasDates }
    val byId = open.associateBy { it.id }
    val a = buildAgenda(open.map { AgendaTask(it.id, it.title, it.dates) }, System.currentTimeMillis(), TimeZone.currentSystemDefault())
    fun List<AgendaEntry>.toWidget() = mapNotNull { e -> byId[e.task.id]?.let { WidgetEntry(it, e.label) } }
    return WidgetState(a.overdue.toWidget(), a.today.toWidget(), a.upcoming.toWidget())
}

/**
 * "Bugün ve yakında" widget'ı: geciken ve bugünkü görevler, yakında başlayacak/son tarihi gelecek görevler
 * (sığdığı kadar, kaydırılabilir).
 */
class RuzWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = RuzAndroid.deps(context).repository
        val initial = repo.tasks.first()
        provideContent {
            // Widget açıkken de görev değişince hemen yenilensin (veri bir kez okunup bırakılmaz).
            val tasks by repo.tasks.collectAsState(initial)
            GlanceTheme { Content(context, buildState(tasks)) }
        }
    }

    companion object {
        /** Veri değişince bütün widget'ları yeniler. */
        suspend fun refresh(context: Context) = RuzWidgets.refresh(context)
    }
}

@Composable
private fun Content(context: Context, s: WidgetState) {
    val colors = GlanceTheme.colors
    val section = WidgetText.section()
    val body = WidgetText.body()
    val late = WidgetText.late()
    val muted = WidgetText.muted()

    Column(
        GlanceModifier.fillMaxSize().background(colors.widgetBackground).cornerRadius(24.dp)
            .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
    ) {
        // Uygulama adı yerine simgesi; dokununca uygulama açılır.
        Image(
            provider = ImageProvider(R.drawable.ic_widget_logo),
            contentDescription = "Ruz'u aç",
            modifier = GlanceModifier.padding(start = 6.dp).size(30.dp).clickable(openAppAction(context)),
        )
        Spacer(GlanceModifier.height(4.dp))
        LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
            item { Text("Bugün", style = section, modifier = GlanceModifier.padding(start = 8.dp, top = 6.dp)) }
            if (s.today.isEmpty() && s.overdue.isEmpty()) {
                item { Text("Bugün için görev yok", style = muted, modifier = GlanceModifier.padding(start = 8.dp, top = 4.dp)) }
            }
            s.overdue.forEach { e ->
                item { WidgetTaskLine(context, e.task, late, e.label, ringColor = colors.error, lateStyle = true, postpone = true) }
            }
            s.today.forEach { e ->
                item { WidgetTaskLine(context, e.task, body, e.label.ifEmpty { null }) }
            }
            if (s.upcoming.isNotEmpty()) {
                item { Text("Yakında", style = section, modifier = GlanceModifier.padding(start = 8.dp, top = 10.dp)) }
                s.upcoming.forEach { e ->
                    item { WidgetTaskLine(context, e.task, body, e.label) }
                }
            }
        }
    }
}

class RuzWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RuzWidget()
}
