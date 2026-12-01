package com.talha.ruz.platform

import androidx.compose.runtime.Composable

/** Yedek dosyası kaydetme/açma (telefonun dosya seçicisiyle). */
interface BackupFiles {
    /** Kaydedilecek yeri kullanıcı seçer; [text] oraya yazılır. Sonuç [onSaved]'e (başarılı mı) gelir. */
    fun save(fileName: String, text: String)

    /** Kullanıcı bir yedek dosyası seçer; içeriği [onOpened]'a gelir. */
    fun open()
}

/** Platform desteklemiyorsa (tarayıcı) null; menüde yedek seçenekleri gizlenir. */
@Composable
expect fun rememberBackupFiles(onSaved: (Boolean) -> Unit, onOpened: (String?) -> Unit): BackupFiles?
