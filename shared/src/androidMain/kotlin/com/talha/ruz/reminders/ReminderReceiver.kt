package com.talha.ruz.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.talha.ruz.platform.RuzAndroid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Alarm çalınca bildirim gösterir ve sıradaki günün alarmını kurar;
 * bildirimdeki "Bitti" / "Ertele" / "Yarına at" düğmelerini işler.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(Reminders.EXTRA_ID) ?: return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = RuzAndroid.deps(app).repository
                when (intent.action) {
                    Reminders.ACTION_FIRE -> {
                        val tasks = repo.tasks.first()
                        val item = tasks.firstOrNull { it.id == id }
                        if (item != null && !item.done) Reminders.show(app, item)
                        // Çalan alarm tükendi; ertesi sabahki (her gün 09:00) yeniden kurulur.
                        Reminders.apply(app, Reminders.plan(tasks))
                    }
                    Reminders.ACTION_POSTPONE -> {
                        NotificationManagerCompat.from(app).cancel(Reminders.notificationId(id))
                        repo.postpone(id, days = 1)
                        Reminders.apply(app, Reminders.plan(repo.tasks.first()))
                    }
                    Reminders.ACTION_DONE -> {
                        repo.setDone(id, true)
                        NotificationManagerCompat.from(app).cancel(Reminders.notificationId(id))
                    }
                    Reminders.ACTION_SNOOZE -> {
                        NotificationManagerCompat.from(app).cancel(Reminders.notificationId(id))
                        Reminders.snooze(app, id)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Telefon yeniden açılınca, uygulama güncellenince ya da saat değişince alarmları yeniden kurar. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val tasks = RuzAndroid.deps(app).repository.tasks.first()
                Reminders.apply(app, Reminders.plan(tasks))
            } finally {
                pending.finish()
            }
        }
    }
}
