package com.talha.ruz.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.Text
import com.talha.ruz.ListPickerActivity
import com.talha.ruz.QuickAddActivity
import com.talha.ruz.QuickVoiceActivity
import com.talha.ruz.R
import com.talha.ruz.data.RuzList
import com.talha.ruz.data.RuzTask
import com.talha.ruz.platform.RuzAndroid
import com.talha.ruz.ui.datesLabel
import com.talha.ruz.ui.isOverdue
import com.talha.ruz.ui.localNow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate

/** Liste widget'ının satırı: görev, girintili mi, kapalı üst görevse alt görev sayısı. */
private data class ListRow(val task: RuzTask, val indent: Boolean, val hiddenChildren: Int)

private data class ListState(val appWidgetId: Int, val list: RuzList?, val rows: List<ListRow>, val today: LocalDate)

/** Her widget'ın gösterdiği liste (widget kimliğine göre); yoksa Hızlı notlar. */
object ListWidgetPrefs {
    private const val FILE = "list_widget"

    /** Seçim değişince açık widget'ın yeniden çizilmesi için sayaç. */
    val version = MutableStateFlow(0)

    fun listId(context: Context, appWidgetId: Int): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("list_$appWidgetId", null)

    fun setListId(context: Context, appWidgetId: Int, listId: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("list_$appWidgetId", listId).apply()
        version.value++
    }
}

private fun buildListState(
    context: Context,
    appWidgetId: Int,
    quick: String,
    lists: List<RuzList>,
    tasks: List<RuzTask>,
): ListState {
    val list = lists.firstOrNull { it.id == ListWidgetPrefs.listId(context, appWidgetId) } ?: lists.firstOrNull { it.id == quick }
    val open = tasks.filter { it.listId == list?.id && !it.done }
    val ids = open.map { it.id }.toSet()
    val cmp: Comparator<RuzTask> = if (list?.sortByDate == true) {
        compareBy({ it.dates.firstAt == null }, { it.dates.firstAt }, { it.order }, { it.createdAt })
    } else {
        compareBy({ it.order }, { it.createdAt })
    }
    val children = open.filter { it.parentId != null && it.parentId in ids }.groupBy { it.parentId!! }
    val rows = buildList {
        open.filter { it.parentId == null || it.parentId !in ids }.sortedWith(cmp).forEach { p ->
            val kids = children[p.id].orEmpty().sortedWith(cmp)
            add(ListRow(p, indent = false, hiddenChildren = if (p.collapsed) kids.size else 0))
            if (!p.collapsed) kids.forEach { add(ListRow(it, indent = true, hiddenChildren = 0)) }
        }
    }
    return ListState(appWidgetId, list, rows, localNow().date)
}

/**
 * Google Görevler gibi liste widget'ı: başlıktaki liste adına dokununca liste değişir (varsayılan Hızlı notlar).
 * 🎤 söyleneni, + alttan açılan panelle yazılanı gösterilen listeye ekler.
 */
class RuzListWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = RuzAndroid.deps(context).repository
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val quick = repo.ensureQuickList()
        val lists0 = repo.lists.first()
        val tasks0 = repo.tasks.first()
        provideContent {
            // Widget açıkken de görevler ya da seçilen liste değişince hemen yenilensin.
            val lists by repo.lists.collectAsState(lists0)
            val tasks by repo.tasks.collectAsState(tasks0)
            val version by ListWidgetPrefs.version.collectAsState()
            val state = version.let { buildListState(context, appWidgetId, quick, lists, tasks) }
            GlanceTheme { ListContent(context, state) }
        }
    }
}

@Composable
private fun ListContent(context: Context, s: ListState) {
    val colors = GlanceTheme.colors
    val listId = s.list?.id
    val now = System.currentTimeMillis()

    fun withList(intent: Intent): Intent = intent.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (listId != null) putExtra(EXTRA_LIST_ID, listId)
        // Her widget kendi niyetini taşısın (aynı niyet birleşmesin).
        data = Uri.parse("ruz://widget/${s.appWidgetId}/${listId ?: ""}")
    }

    Column(
        GlanceModifier.fillMaxSize().background(colors.widgetBackground).cornerRadius(24.dp)
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // Liste adı ▾: dokununca liste seçici açılır.
            Row(
                GlanceModifier.defaultWeight().padding(start = 8.dp, top = 4.dp, bottom = 4.dp).clickable(
                    actionStartActivity(
                        withList(Intent(context, ListPickerActivity::class.java))
                            .putExtra(ListPickerActivity.EXTRA_WIDGET_ID, s.appWidgetId),
                    ),
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text((s.list?.name ?: "Hızlı notlar").uppercase(), style = WidgetText.title(), maxLines = 1)
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_dropdown),
                    contentDescription = "Liste seç",
                    colorFilter = ColorFilter.tint(colors.onSurface),
                    modifier = GlanceModifier.size(24.dp),
                )
            }
            WidgetPill(
                R.drawable.ic_widget_mic,
                "Sesle ekle",
                actionStartActivity(withList(Intent(context, QuickVoiceActivity::class.java))),
            )
            Spacer(GlanceModifier.width(8.dp))
            WidgetPill(
                R.drawable.ic_widget_add,
                "Yeni görev",
                actionStartActivity(withList(Intent(context, QuickAddActivity::class.java))),
            )
        }
        Spacer(GlanceModifier.height(6.dp))
        LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
            if (s.rows.isEmpty()) {
                item {
                    Text(
                        "Görev yok. 🎤 ya da + ile ekle.",
                        style = WidgetText.muted(),
                        modifier = GlanceModifier.padding(start = 8.dp, top = 8.dp),
                    )
                }
            }
            s.rows.forEach { r ->
                val overdue = r.task.isOverdue(now)
                val trailing = when {
                    r.hiddenChildren > 0 -> "${r.hiddenChildren} görev"
                    else -> datesLabel(r.task.dates, s.today)
                }
                item {
                    WidgetTaskLine(
                        context,
                        r.task,
                        if (overdue) WidgetText.late() else WidgetText.body(),
                        trailing,
                        ringColor = if (overdue) colors.error else colors.onSurfaceVariant,
                        indent = r.indent,
                    )
                }
            }
        }
    }
}

/** Widget'tan açılan ekranlara gösterilen listenin kimliği. */
const val EXTRA_LIST_ID = "ruz.listId"

class RuzListWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RuzListWidget()
}
