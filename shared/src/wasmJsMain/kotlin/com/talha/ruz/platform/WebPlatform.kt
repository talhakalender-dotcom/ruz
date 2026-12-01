package com.talha.ruz.platform

import androidx.compose.runtime.Composable
import com.talha.ruz.data.sampleRepository
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/** Tarayıcı deneme sürümü: örnek verilerle bellekte çalışır, mikrofon ve bildirim yok. */
fun createWebDeps(appVersion: String): RuzDeps {
    val tz = TimeZone.currentSystemDefault()
    val today = Clock.System.now().toLocalDateTime(tz).date
    return RuzDeps(
        repository = sampleRepository(today, tz),
        platform = object : PlatformActions {},
        appVersion = appVersion,
        isPreview = true,
    )
}

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

@Composable
actual fun rememberSpeechInput(onText: (String) -> Unit): (() -> Unit)? = null

@Composable
actual fun rememberBackupFiles(onSaved: (Boolean) -> Unit, onOpened: (String?) -> Unit): BackupFiles? = null
