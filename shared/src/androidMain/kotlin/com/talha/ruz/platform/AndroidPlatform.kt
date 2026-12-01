package com.talha.ruz.platform

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.talha.ruz.data.SqlTaskRepository
import com.talha.ruz.db.RuzDatabase
import com.talha.ruz.reminders.Reminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Süreç boyunca tek bağımlılık seti. Uygulama, bildirim düğmeleri ve açılış alıcısı aynı veritabanını kullanır.
 */
object RuzAndroid {
    @Volatile
    private var instance: RuzDeps? = null

    fun deps(context: Context, appVersion: String = ""): RuzDeps =
        instance ?: synchronized(this) {
            instance ?: build(context.applicationContext, appVersion).also { instance = it }
        }

    private fun build(app: Context, appVersion: String): RuzDeps {
        // Eski (gelen kutusu/kategori) sürümün deneme veritabanı artık kullanılmıyor.
        if (app.getDatabasePath("ruz.db").exists()) app.deleteDatabase("ruz.db")
        val driver = AndroidSqliteDriver(RuzDatabase.Schema, app, "ruz-gorevler.db")
        val repository = SqlTaskRepository(RuzDatabase(driver), Dispatchers.IO)
        val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        Reminders.start(app, repository, background)
        // Haftalık otomatik yedek (İndirilenler/Ruz).
        background.launch { runCatching { AutoBackup.runIfDue(app, repository) } }
        return RuzDeps(
            repository = repository,
            platform = AndroidPlatformActions,
            appVersion = appVersion,
        )
    }
}

fun createRuzDeps(context: Context, appVersion: String): RuzDeps = RuzAndroid.deps(context, appVersion)

private object AndroidPlatformActions : PlatformActions {
    override val remindersSupported: Boolean get() = true
}

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
}
