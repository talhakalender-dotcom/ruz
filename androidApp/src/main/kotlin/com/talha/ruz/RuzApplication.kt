package com.talha.ruz

import android.app.Application
import com.talha.ruz.platform.RuzDeps
import com.talha.ruz.platform.createRuzDeps
import com.talha.ruz.watch.WatchBridge
import com.talha.ruz.widget.RuzWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class RuzApplication : Application() {
    /** Uygulama boyunca tek veritabanı. */
    val deps: RuzDeps by lazy { createRuzDeps(this, BuildConfig.VERSION_NAME) }

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        // Görevler değişince ana ekran widget'ı yenilensin.
        val repo = deps.repository
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            repo.tasks
                .drop(1)
                .debounce(300)
                .collect { runCatching { RuzWidgets.refresh(this@RuzApplication) } }
        }
        // Galaxy Watch: açılışta ve her değişiklikte gündemi saate gönder.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            repo.tasks
                .debounce(500)
                .collect { WatchBridge.publish(this@RuzApplication, it) }
        }
    }
}
