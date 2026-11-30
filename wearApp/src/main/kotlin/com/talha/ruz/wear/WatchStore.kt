package com.talha.ruz.wear

import android.content.ComponentName
import android.content.Context
import android.util.Base64
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.talha.ruz.agenda.Agenda
import com.talha.ruz.agenda.AgendaPayload
import com.talha.ruz.agenda.AgendaTask
import com.talha.ruz.agenda.WatchPaths
import com.talha.ruz.agenda.buildAgenda
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.datetime.TimeZone

/** Telefondan gelen son gündemin saatteki kopyası (döşeme ve gösterge de buradan okur). */
object WatchStore {
    private const val FILE = "ruz_watch"
    private const val KEY = "agenda"

    /** Gündem değişince artar; ekran yeniden çizilir. */
    val version = MutableStateFlow(0)

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun hasData(context: Context): Boolean = prefs(context).contains(KEY)

    fun load(context: Context): List<AgendaTask> {
        val s = prefs(context).getString(KEY, null) ?: return emptyList()
        return runCatching { payloadOf(DataMap.fromByteArray(Base64.decode(s, Base64.NO_WRAP))).tasks() }
            .getOrDefault(emptyList())
    }

    fun agenda(context: Context): Agenda =
        buildAgenda(load(context), System.currentTimeMillis(), TimeZone.currentSystemDefault())

    fun save(context: Context, map: DataMap) {
        prefs(context).edit().putString(KEY, Base64.encodeToString(map.toByteArray(), Base64.NO_WRAP)).apply()
        version.value++
        refreshSurfaces(context)
    }

    /** Saatte tamamlanan görev telefondan yeni gündem gelmeden de listeden düşsün. */
    fun removeLocal(context: Context, id: String) {
        save(context, mapOf(load(context).filter { it.id != id }))
    }

    /** Telefondaki son gündemi Data Layer'dan doğrudan oku (uygulama açılınca). */
    suspend fun pull(context: Context) {
        runCatching {
            val buffer = Wearable.getDataClient(context).dataItems.await()
            try {
                for (item in buffer) {
                    if (item.uri.path == WatchPaths.AGENDA) save(context, DataMapItem.fromDataItem(item).dataMap)
                }
            } finally {
                buffer.release()
            }
        }
    }

    private fun payloadOf(m: DataMap) = AgendaPayload(
        ids = m.getStringArray("ids") ?: emptyArray(),
        titles = m.getStringArray("titles") ?: emptyArray(),
        starts = m.getLongArray("starts") ?: LongArray(0),
        dues = m.getLongArray("dues") ?: LongArray(0),
        flags = m.getLongArray("flags") ?: LongArray(0),
    )

    private fun mapOf(tasks: List<AgendaTask>): DataMap {
        val p = AgendaPayload.of(tasks)
        return DataMap().apply {
            putStringArray("ids", p.ids)
            putStringArray("titles", p.titles)
            putLongArray("starts", p.starts)
            putLongArray("dues", p.dues)
            putLongArray("flags", p.flags)
        }
    }

    private fun refreshSurfaces(context: Context) {
        runCatching { TileService.getUpdater(context).requestUpdate(RuzTileService::class.java) }
        runCatching {
            ComplicationDataSourceUpdateRequester
                .create(context, ComponentName(context, RuzComplicationService::class.java))
                .requestUpdateAll()
        }
    }
}

/** Saat → telefon iletileri. */
object Phone {
    /** En az bir bağlı telefona ulaştıysa true. */
    suspend fun send(context: Context, path: String, text: String): Boolean = runCatching {
        val nodes = Wearable.getNodeClient(context).connectedNodes.await()
        var ok = false
        for (n in nodes) {
            runCatching {
                Wearable.getMessageClient(context).sendMessage(n.id, path, text.toByteArray(Charsets.UTF_8)).await()
                ok = true
            }
        }
        ok
    }.getOrDefault(false)
}
