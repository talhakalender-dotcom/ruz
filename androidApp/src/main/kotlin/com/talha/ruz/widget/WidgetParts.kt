package com.talha.ruz.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.talha.ruz.MainActivity
import com.talha.ruz.R
import com.talha.ruz.data.RuzTask
import com.talha.ruz.platform.RuzAndroid

/** İki widget'ın ortak yazı ölçüleri (Google Görevler widget'ıyla aynı ölçek). */
internal object WidgetText {
    @Composable fun title() = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    @Composable fun section() = TextStyle(color = GlanceTheme.colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    @Composable fun body() = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 17.sp)
    @Composable fun late() = TextStyle(color = GlanceTheme.colors.error, fontSize = 17.sp)
    @Composable fun muted() = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp)
    @Composable fun lateSmall() = TextStyle(color = GlanceTheme.colors.error, fontSize = 14.sp)
    @Composable fun chip() = TextStyle(color = GlanceTheme.colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
}

internal val TaskIdKey = ActionParameters.Key<String>("taskId")

/** Uygulamayı açar (isteğe bağlı ek bilgiyle). */
internal fun openAppAction(context: Context, extra: (Intent) -> Unit = {}): Action = actionStartActivity(
    Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .apply(extra),
)

/** Uygulamada görevin detayını açar. */
internal fun openTaskAction(context: Context, id: String): Action = openAppAction(context) {
    it.data = Uri.parse("ruz://gorev/$id")
    it.putExtra(MainActivity.EXTRA_OPEN_TASK, id)
}

/** Mavi hap düğme (mikrofon, +). */
@Composable
internal fun WidgetPill(icon: Int, description: String, onClick: Action) {
    val colors = GlanceTheme.colors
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

/**
 * Görev satırı: yuvarlak tik (dokununca tamamlanır), ad (dokununca detay), sağda küçük not.
 * [postpone]: sonda "→ yarın" düğmesi (geciken görevler için).
 */
@Composable
internal fun WidgetTaskLine(
    context: Context,
    t: RuzTask,
    style: TextStyle,
    trailing: String?,
    ringColor: ColorProvider = GlanceTheme.colors.onSurfaceVariant,
    indent: Boolean = false,
    lateStyle: Boolean = false,
    postpone: Boolean = false,
) {
    Row(
        GlanceModifier.fillMaxWidth().padding(start = if (indent) 32.dp else 0.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            GlanceModifier.size(40.dp).clickable(actionRunCallback<CompleteTaskAction>(actionParametersOf(TaskIdKey to t.id))),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_ring),
                contentDescription = "Tamamla",
                colorFilter = ColorFilter.tint(ringColor),
                modifier = GlanceModifier.size(26.dp),
            )
        }
        Text(
            t.title,
            style = style,
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight().padding(start = 10.dp).clickable(openTaskAction(context, t.id)),
        )
        if (trailing != null) {
            Text(
                trailing,
                style = if (lateStyle) WidgetText.lateSmall() else WidgetText.muted(),
                maxLines = 1,
                modifier = GlanceModifier.padding(start = 6.dp),
            )
        }
        if (postpone) {
            Box(
                GlanceModifier.padding(start = 6.dp).height(32.dp)
                    .background(GlanceTheme.colors.secondaryContainer).cornerRadius(16.dp)
                    .clickable(actionRunCallback<PostponeTaskAction>(actionParametersOf(TaskIdKey to t.id))),
                contentAlignment = Alignment.Center,
            ) {
                Text("→ yarın", style = WidgetText.chip(), modifier = GlanceModifier.padding(horizontal = 10.dp))
            }
        }
    }
}

/** Widget'ta "→ yarın": görevin tarihi yarına alınır (süresi korunur, bağlı ardıllar kayar). */
class PostponeTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        RuzAndroid.deps(context).repository.postpone(id, days = 1)
        RuzWidgets.refresh(context)
    }
}

/** Widget'ta tike dokununca görev tamamlanır (tekrar ediyorsa sıradaki tekrar eklenir). */
class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        RuzAndroid.deps(context).repository.setDone(id, true)
        RuzWidgets.refresh(context)
    }
}

/** Bütün Ruz widget'ları. */
object RuzWidgets {
    /** Veri değişince iki widget'ı da yeniler. */
    suspend fun refresh(context: Context) {
        RuzWidget().updateAll(context)
        RuzListWidget().updateAll(context)
    }
}
