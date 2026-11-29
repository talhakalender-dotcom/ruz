package com.talha.ruz.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ColorFilter
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.talha.ruz.MainActivity
import com.talha.ruz.QuickAddActivity
import com.talha.ruz.QuickVoiceActivity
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

private suspend fun loadState(context: Context): WidgetState {
    val repo = RuzAndroid.deps(context).repository
    val today = localNow().date
    val now = System.currentTimeMillis()
    val open = repo.tasks.first().filter { !it.done && it.hasDates }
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
 * Ana ekran widget'ı: geciken ve bugünkü görevler, yakında başlayacak/son tarihi gelecek görevler
 * (sığdığı kadar, kaydırılabilir), 🎤 ile Hızlı notlara sesli ekleme ve + ile yeni görev.
 */
class RuzWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = loadState(context)
        provideContent {
            GlanceTheme { Content(context, state) }
        }
    }

    companion object {
        /** Veri değişince bütün widget'ları yeniler. */
        suspend fun refresh(context: Context) = RuzWidget().updateAll(context)
    }
}

private val TaskIdKey = ActionParameters.Key<String>("taskId")

@Composable
private fun Content(context: Context, s: WidgetState) {
    val colors = GlanceTheme.colors
    // Yazı boyutları Google Görevler widget'ıyla aynı ölçekte.
    val title = TextStyle(color = colors.onSurface, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    val section = TextStyle(color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    val body = TextStyle(color = colors.onSurface, fontSize = 17.sp)
    val late = TextStyle(color = colors.error, fontSize = 17.sp)
    val muted = TextStyle(color = colors.onSurfaceVariant, fontSize = 14.sp)

    fun openApp(extra: (Intent) -> Unit = {}) = actionStartActivity(
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply(extra),
    )

    fun openTask(id: String) = openApp {
        it.data = Uri.parse("ruz://gorev/$id")
        it.putExtra(MainActivity.EXTRA_OPEN_TASK, id)
    }

    @Composable
    fun Pill(icon: Int, description: String, onClick: androidx.glance.action.Action) {
        Box(
            GlanceModifier.width(64.dp).height(40.dp).background(colors.primary).cornerRadius(20.dp).clickable(onClick),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(icon),
                contentDescription = description,
                colorFilter = ColorFilter.tint(colors.onPrimary),
                modifier = GlanceModifier.size(24.dp),
            )
        }
    }

    @Composable
    fun TaskLine(t: RuzTask, style: TextStyle, trailing: String?) {
        Row(GlanceModifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                GlanceModifier.size(40.dp)
                    .clickable(actionRunCallback<CompleteTaskAction>(actionParametersOf(TaskIdKey to t.id))),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_ring),
                    contentDescription = "Tamamla",
                    colorFilter = ColorFilter.tint(if (style == late) colors.error else colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(26.dp),
                )
            }
            Text(
                t.title,
                style = style,
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight().padding(start = 10.dp).clickable(openTask(t.id)),
            )
            if (trailing != null) Text(trailing, style = muted, modifier = GlanceModifier.padding(start = 6.dp))
        }
    }

    Column(
        GlanceModifier.fillMaxSize().background(colors.widgetBackground).cornerRadius(24.dp)
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
    ) {
        Row(GlanceModifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Ruz", style = title, modifier = GlanceModifier.defaultWeight().clickable(openApp()))
            Pill(
                R.drawable.ic_widget_mic,
                "Sesle Hızlı not",
                actionStartActivity(Intent(context, QuickVoiceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)),
            )
            Spacer(GlanceModifier.width(8.dp))
            Pill(
                R.drawable.ic_widget_add,
                "Yeni görev",
                actionStartActivity(Intent(context, QuickAddActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)),
            )
        }
        Spacer(GlanceModifier.height(4.dp))
        LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
            item { Text("Bugün", style = section, modifier = GlanceModifier.padding(start = 8.dp, top = 6.dp)) }
            if (s.today.isEmpty() && s.overdue.isEmpty()) {
                item { Text("Bugün için görev yok", style = muted, modifier = GlanceModifier.padding(start = 8.dp, top = 4.dp)) }
            }
            s.overdue.forEach { t ->
                item { TaskLine(t, late, "gecikti") }
            }
            s.today.forEach { t ->
                val time = t.dates.startAt?.takeIf { t.dates.startHasTime }?.let { hhmm(epochToLocal(it).time) }
                    ?: t.dates.dueAt?.takeIf { t.dates.dueHasTime }?.let { "son " + hhmm(epochToLocal(it).time) }
                item { TaskLine(t, body, time) }
            }
            if (s.upcoming.isNotEmpty()) {
                item { Text("Yakında", style = section, modifier = GlanceModifier.padding(start = 8.dp, top = 10.dp)) }
                s.upcoming.forEach { u ->
                    val day = when (u.days) {
                        1 -> "yarın"
                        else -> "${u.days} gün"
                    }
                    item { TaskLine(u.task, body, "$day · " + if (u.isDue) "son tarih" else "başlıyor") }
                }
            }
        }
    }
}

/** Widget'ta tike dokununca görev tamamlanır (tekrar ediyorsa sıradaki tekrar eklenir). */
class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        RuzAndroid.deps(context).repository.setDone(id, true)
        RuzWidget.refresh(context)
    }
}

class RuzWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RuzWidget()
}
