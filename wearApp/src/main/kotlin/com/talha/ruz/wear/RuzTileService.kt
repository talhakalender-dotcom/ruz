package com.talha.ruz.wear

import android.content.Context
import androidx.concurrent.futures.ResolvableFuture
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.talha.ruz.agenda.Agenda
import com.talha.ruz.agenda.AgendaEntry

private const val RES_VERSION = "1"
private const val WHITE = 0xFFFFFFFF.toInt()
private const val MUTED = 0xFFB0B5BA.toInt()
private const val LATE = 0xFFFF8A80.toInt()
private const val BLUE = 0xFF1A73E8.toInt()

/** Döşeme: saat yüzünden kaydırınca bugünün (yoksa yakındaki) ilk görevleri ve 🎤 düğmesi. */
class RuzTileService : TileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion(RES_VERSION)
            // Gün dönünce "bugün" değişsin diye yarım saatte bir yenilenir.
            .setFreshnessIntervalMillis(30 * 60_000L)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(this, WatchStore.agenda(this))))
            .build()
        return done(tile)
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> {
        val mic = ResourceBuilders.ImageResource.Builder()
            .setAndroidResourceByResId(
                ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(R.drawable.ic_mic).build(),
            )
            .build()
        return done(ResourceBuilders.Resources.Builder().setVersion(RES_VERSION).addIdToImageMapping("mic", mic).build())
    }

    private fun <T> done(value: T): ListenableFuture<T> = ResolvableFuture.create<T>().also { it.set(value) }
}

private fun launch(context: Context, cls: Class<*>): ModifiersBuilders.Clickable =
    ModifiersBuilders.Clickable.Builder()
        .setId(cls.simpleName)
        .setOnClick(
            ActionBuilders.LaunchAction.Builder()
                .setAndroidActivity(
                    ActionBuilders.AndroidActivity.Builder()
                        .setPackageName(context.packageName)
                        .setClassName(cls.name)
                        .build(),
                )
                .build(),
        )
        .build()

private fun text(value: String, size: Float, color: Int): LayoutElementBuilders.Text =
    LayoutElementBuilders.Text.Builder()
        .setText(value)
        .setMaxLines(1)
        .setFontStyle(
            LayoutElementBuilders.FontStyle.Builder()
                .setSize(sp(size))
                .setColor(argb(color))
                .build(),
        )
        .build()

private fun layout(context: Context, a: Agenda): LayoutElementBuilders.LayoutElement {
    val todayEntries: List<Pair<AgendaEntry, Boolean>> = a.overdue.map { it to true } + a.today.map { it to false }
    val (header, shown) = when {
        todayEntries.isNotEmpty() -> "Bugün · ${a.todayCount} görev" to todayEntries.take(3)
        a.upcoming.isNotEmpty() -> "Bugün boş · yakında" to a.upcoming.take(3).map { it to false }
        else -> "Görev yok" to emptyList()
    }

    val column = LayoutElementBuilders.Column.Builder()
        .setWidth(expand())
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        .addContent(text(header, 13f, MUTED))
        .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(6f)).build())

    shown.forEach { (e, late) ->
        column.addContent(text(e.task.title, 16f, if (late) LATE else WHITE))
        if (e.label.isNotEmpty()) column.addContent(text(e.label, 12f, if (late) LATE else MUTED))
        column.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(4f)).build())
    }

    val micButton = LayoutElementBuilders.Box.Builder()
        .setWidth(dp(52f))
        .setHeight(dp(52f))
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setBackground(
                    ModifiersBuilders.Background.Builder()
                        .setColor(argb(BLUE))
                        .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(26f)).build())
                        .build(),
                )
                .setClickable(launch(context, VoiceNoteActivity::class.java))
                .build(),
        )
        .addContent(
            LayoutElementBuilders.Image.Builder()
                .setResourceId("mic")
                .setWidth(dp(26f))
                .setHeight(dp(26f))
                .build(),
        )
        .build()
    column.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(4f)).build())
    column.addContent(micButton)

    // Görevlere dokunmak uygulamayı açar; kenarlardan taşmasın diye iç boşluk.
    return LayoutElementBuilders.Box.Builder()
        .setWidth(expand())
        .setHeight(expand())
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setPadding(ModifiersBuilders.Padding.Builder().setStart(dp(28f)).setEnd(dp(28f)).build())
                .setClickable(launch(context, WatchActivity::class.java))
                .build(),
        )
        .addContent(column.build())
        .build()
}
