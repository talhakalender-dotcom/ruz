package com.talha.ruz.platform

import androidx.compose.runtime.Composable
import com.talha.ruz.data.TaskRepository

/** Telefona özel küçük işler. */
interface PlatformActions {
    /** Bu platform alarm/bildirim kurabiliyor mu? (Tarayıcıda hayır.) */
    val remindersSupported: Boolean get() = false
}

/** Uygulamanın bağımlılıkları; platform tarafı kurar, arayüz kullanır. */
class RuzDeps(
    val repository: TaskRepository,
    val platform: PlatformActions,
    val appVersion: String,
    /** Tarayıcı deneme sürümü: örnek veriler, sayfa yenilenince sıfırlanır. */
    val isPreview: Boolean = false,
)

/** Geri tuşu. Android'de sistem geri hareketine bağlanır. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
