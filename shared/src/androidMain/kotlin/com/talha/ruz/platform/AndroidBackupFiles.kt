package com.talha.ruz.platform

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** Android'in dosya seçicisi: "Yedekle" kaydedilecek yeri, "Geri yükle" açılacak dosyayı sordurur. */
@Composable
actual fun rememberBackupFiles(onSaved: (Boolean) -> Unit, onOpened: (String?) -> Unit): BackupFiles? {
    val context = LocalContext.current
    val saved by rememberUpdatedState(onSaved)
    val opened by rememberUpdatedState(onOpened)
    var pendingText by remember { mutableStateOf<String?>(null) }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        val text = pendingText
        pendingText = null
        if (uri == null || text == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        }.isSuccess
        saved(ok)
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()
        opened(text)
    }
    return remember(create, pick) {
        object : BackupFiles {
            override fun save(fileName: String, text: String) {
                pendingText = text
                create.launch(fileName)
            }

            override fun open() {
                pick.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
            }
        }
    }
}
