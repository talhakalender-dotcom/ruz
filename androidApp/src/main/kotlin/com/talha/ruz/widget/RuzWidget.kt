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
import com.talha.ruz.data.RuzTask
import com.talha.ruz.platform.RuzAndroid
import com.talha.ruz.ui.epochToLocal
import com.talha.ruz.ui.hhmm
import com.talha.ruz.ui.isOverdue
import com.talha.ruz.ui.localNow
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

/** Yakında bölümündeki bir görev: en yakın tarihi, kaç gün kaldığı, başlangıç mı son tarih mi. */
private data class Upcoming(val task: RuzTask, val days: Int, val isDue: Boolean, val at: Long)

/** Widget'ın gösterdiği anlık durum. */
private data class WidgetState(
    val today: List<RuzTask>,
    val overdue: List<RuzTask>,
    val upcoming: List<Upcoming>,
)

private fun LocalDate.of(ms: Long?): LocalDate? = ms?.let { epochToLocal(it).date }

private fun buildState(tasks: List<RuzTask>): WidgetState {
    val today = localNow().date
    val now = System.currentTimeMillis()
    val open = tasks.filter { !it.done && it.hasDates }
    val overdue = open.filter { it.isOverdue(now) }.sortedBy { it.dates.dueAt }
    val todayTasks = open
        .filter { it !in overdue }
        .filter { today.of(it.dates.startAt) == today || today.of(it.dates.dueAt) == today }
        .sortedWith(compareBy({ it.dates.firstHasTime.not() }, { it.dates.firstAt }))
    val shown = (overdue + todayTasks).map { it.id }.toSet()
    val upcoming = open.filter { it.id !in shown }.mapNotNull { t ->
        // Bugünden sonraki ilk olay: başlangıç ya da son tarih.
        val events = listOfNotNull(
            t.dates.startAt?.let { Triple(it, false, today.of(it)!!) },
            t.dates.dueAt?.let { Triple(it, true, today.of(it)!!) },
        ).filter { it.third > today }.sortedBy { it.first }
        events.firstOrNull()?.let { (at, isDue, day) -> Upcoming(t, today.daysUntil(day), isDue, at) }
    }.sortedBy { it.at }
    return WidgetState(todayTasks, overdue, upcoming)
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
            s.overdue.forEach { t ->
                item { WidgetTaskLine(context, t, late, "gecikti", ringColor = colors.error) }
            }
            s.today.forEach { t ->
                val time = t.dates.startAt?.takeIf { t.dates.startHasTime }?.let { hhmm(epochToLocal(it).time) }
                    ?: t.dates.dueAt?.takeIf { t.dates.dueHasTime }?.let { "son " + hhmm(epochToLocal(it).time) }
                item { WidgetTaskLine(context, t, body, time) }
            }
            if (s.upcoming.isNotEmpty()) {
                item { Text("Yakında", style = section, modifier = GlanceModifier.padding(start = 8.dp, top = 10.dp)) }
                s.upcoming.forEach { u ->
                    val day = when (u.days) {
                        1 -> "yarın"
                        else -> "${u.days} gün"
                    }
                    item { WidgetTaskLine(context, u.task, body, "$day · " + if (u.isDue) "son tarih" else "başlıyor") }
                }
            }
        }
    }
}

class RuzWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RuzWidget()
}
