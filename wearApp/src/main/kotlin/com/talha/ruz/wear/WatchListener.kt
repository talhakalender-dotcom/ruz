package com.talha.ruz.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import com.talha.ruz.agenda.WatchPaths

/** Telefondaki Ruz gündemi değiştirince (görev eklendi, tamamlandı, tarih değişti) saatteki kopyayı yeniler. */
class WatchListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        for (e in events) {
            if (e.type == DataEvent.TYPE_CHANGED && e.dataItem.uri.path == WatchPaths.AGENDA) {
                WatchStore.save(applicationContext, DataMapItem.fromDataItem(e.dataItem).dataMap)
            }
        }
    }
}
