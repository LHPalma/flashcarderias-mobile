package io.github.lhpalma.flashcards.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.lhpalma.flashcards.FlashcardsApp
import io.github.lhpalma.flashcards.MainActivity
import io.github.lhpalma.flashcards.R
import io.github.lhpalma.flashcards.core.nextReminderAt
import io.github.lhpalma.flashcards.core.reminderText
import io.github.lhpalma.flashcards.core.shouldNotifyNow
import io.github.lhpalma.flashcards.data.Settings
import java.util.concurrent.TimeUnit

/** Agenda (ou cancela) a tarefa diária do lembrete conforme os ajustes. */
object ReminderScheduler {
    private const val WORK = "daily-reminder"

    /**
     * [replace] refaz o agendamento (horário mudou ou o lembrete acabou de ser ligado). Sem ele, só garante que
     * a tarefa existe, sem mexer numa que já está agendada (é o que o app faz ao abrir).
     */
    fun apply(context: Context, s: Settings, replace: Boolean = true) {
        val wm = WorkManager.getInstance(context)
        if (!s.reminderEnabled) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val now = System.currentTimeMillis()
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(nextReminderAt(now, s.reminderHour, s.reminderMinute) - now, TimeUnit.MILLISECONDS)
            .build()
        val policy = if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP
        wm.enqueueUniquePeriodicWork(WORK, policy, request)
    }
}

/** Roda uma vez por dia, perto do horário escolhido, e avisa se há fichas para hoje. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FlashcardsApp
        val s = app.repo.settings()
        val now = System.currentTimeMillis()
        if (!s.reminderEnabled || !shouldNotifyNow(now, s.reminderHour, s.reminderMinute)) return Result.success()
        val todo = app.repo.todoToday(now)
        if (todo > 0) Notifications.showReminder(applicationContext, todo)
        return Result.success()
    }
}

object Notifications {
    const val CHANNEL = "daily"
    const val REMINDER_ID = 1

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Lembrete diário", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avisa no horário escolhido quando há fichas para revisar."
            },
        )
    }

    /** Sem permissão (ou com as notificações desligadas nos ajustes do Android), não faz nada. */
    fun showReminder(context: Context, todo: Int) {
        val nmc = NotificationManagerCompat.from(context)
        if (!nmc.areNotificationsEnabled()) return
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_reminder)
            .setContentTitle("Hora de revisar")
            .setContentText(reminderText(todo))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nmc.notify(REMINDER_ID, n)
        } catch (e: SecurityException) {
            // permissão retirada entre a checagem e o aviso: só não avisa
        }
    }
}
