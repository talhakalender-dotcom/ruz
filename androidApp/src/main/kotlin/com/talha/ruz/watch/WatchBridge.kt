package com.talha.ruz.watch

import android.content.Context
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.talha.ruz.agenda.AgendaPayload
import com.talha.ruz.agenda.AgendaTask
import com.talha.ruz.agenda.WatchPaths
import com.talha.ruz.data.RuzTask
import com.talha.ruz.platform.RuzAndroid
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await

/** Telefondaki Ruz → Galaxy Watch: açık ve tarihli görevleri saate Bluetooth ile gönderir (bulut yok). */
object WatchBridge {
    suspend fun publish(context: Context, tasks: List<RuzTask>) {
        val open = tasks.filter { !it.done && it.hasDates }.map { AgendaTask(it.id, it.title, it.dates) }
        val p = AgendaPayload.of(open)
        val req = PutDataMapRequest.create(WatchPaths.AGENDA)
        req.dataMap.apply {
            putStringArray("ids", p.ids)
            putStringArray("titles", p.titles)
            putLongArray("starts", p.starts)
            putLongArray("dues", p.dues)
            putLongArray("flags", p.flags)
        }
        // Saat bağlı değilse ya da Google Play hizmetleri yoksa sessizce geçilir.
        runCatching { Wearable.getDataClient(context).putDataItem(req.asPutDataRequest().setUrgent()).await() }
    }

    suspend fun publishNow(context: Context) {
        val repo = RuzAndroid.deps(context).repository
        publish(context, repo.tasks.first())
    }
}

/** Saat → telefon: saatte tamamlanan, ileri alınan görev ve sesle söylenen Hızlı not. */
class PhoneWearListener : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val text = String(event.data, Charsets.UTF_8).trim()
        if (text.isEmpty()) return
        val repo = RuzAndroid.deps(applicationContext).repository
        // Bu çağrı arka plan iş parçacığında gelir; kısa veritabanı işi için beklemek sorun değil.
        runBlocking {
            when (event.path) {
                WatchPaths.DONE -> repo.setDone(text, true)
                WatchPaths.ADD -> repo.addTask(repo.ensureQuickList(), text)
                WatchPaths.POSTPONE -> {
                    val id = text.substringBefore('|')
                    val days = text.substringAfter('|', "1").toIntOrNull()?.coerceIn(1, 30) ?: 1
                    repo.postpone(id, days)
                }
                else -> return@runBlocking
            }
            WatchBridge.publishNow(applicationContext)
        }
    }
}
