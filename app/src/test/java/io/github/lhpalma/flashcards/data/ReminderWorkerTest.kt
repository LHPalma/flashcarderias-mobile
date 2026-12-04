package io.github.lhpalma.flashcards.data

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import io.github.lhpalma.flashcards.FlashcardsApp
import io.github.lhpalma.flashcards.core.ParsedCard
import io.github.lhpalma.flashcards.reminder.ReminderWorker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
class ReminderWorkerTest {
    private val app = ApplicationProvider.getApplicationContext<FlashcardsApp>()
    private val nm get() = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /** Lembrete ligado para "agora", para a tarefa estar dentro do horário. */
    private fun enableNow() = runBlocking {
        val t = LocalTime.now()
        app.repo.saveSettings(Settings(reminderEnabled = true, reminderHour = t.hour, reminderMinute = t.minute))
    }

    private fun run(): ListenableWorker.Result = runBlocking { TestListenableWorkerBuilder<ReminderWorker>(app).build().doWork() }

    @Test fun `avisa quando ha fichas para hoje`() {
        runBlocking { app.repo.importDeck(listOf("D"), listOf(ParsedCard("f", "v", emptyList()), ParsedCard("g", "w", emptyList()))) }
        enableNow()
        assertTrue(run() is ListenableWorker.Result.Success)
        val n = shadowOf(nm).allNotifications.single()
        assertEquals("2 fichas para revisar hoje", shadowOf(n).contentText)
    }

    @Test fun `nao avisa sem fichas para hoje nem com o lembrete desligado`() {
        enableNow()
        run()
        assertEquals(0, shadowOf(nm).allNotifications.size)

        runBlocking {
            app.repo.importDeck(listOf("D"), listOf(ParsedCard("f", "v", emptyList())))
            app.repo.saveSettings(Settings(reminderEnabled = false))
        }
        run()
        assertEquals(0, shadowOf(nm).allNotifications.size)
    }
}
