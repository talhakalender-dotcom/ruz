package com.talha.ruz.platform

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import com.talha.ruz.data.Backup
import com.talha.ruz.data.TaskRepository
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * Haftalık otomatik yedek: telefonun İndirilenler/Ruz klasörüne "ruz-yedek-YYYY-AA-GG.json".
 * Uygulama (ya da widget) her açıldığında bakılır; son yedekten 7 gün geçtiyse alınır. Son 4 yedek tutulur.
 * İzin gerekmez (uygulama kendi dosyalarını yazar ve siler).
 */
object AutoBackup {
    private const val PREFS = "ruz_yedek"
    private const val KEY_LAST = "son"
    private const val WEEK_MS = 7 * 86_400_000L
    private const val KEEP = 4
    private const val FOLDER = "Download/Ruz/"
    private const val PREFIX = "ruz-yedek-"

    suspend fun runIfDue(context: Context, repository: TaskRepository) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(KEY_LAST, 0L) < WEEK_MS) return
        val data = repository.exportAll()
        // Boş (yeni kurulmuş) uygulama yedek almaz; eski iyi yedekleri yenilerle itmesin.
        if (data.tasks.isEmpty()) return
        val text = Backup.encode(data, now)
        val ok = runCatching { write(context, fileName(now), text) }.isSuccess
        if (ok) {
            prefs.edit().putLong(KEY_LAST, now).apply()
            runCatching { prune(context) }
        }
    }

    /** "ruz-yedek-2026-12-02.json" */
    fun fileName(now: Long): String {
        val d = Instant.fromEpochMilliseconds(now).toLocalDateTime(TimeZone.currentSystemDefault()).date
        return "$PREFIX$d.json"
    }

    private fun write(context: Context, name: String, text: String) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, FOLDER)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("yazılamadı")
        try {
            resolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    /** En yeni [KEEP] yedek kalır, eskileri silinir. */
    private fun prune(context: Context) {
        val resolver = context.contentResolver
        val ids = ArrayList<Long>()
        resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
            arrayOf(FOLDER, "$PREFIX%"),
            "${MediaStore.Downloads.DATE_ADDED} DESC",
        )?.use { c ->
            while (c.moveToNext()) ids += c.getLong(0)
        }
        ids.drop(KEEP).forEach { id ->
            resolver.delete(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id), null, null)
        }
    }
}
