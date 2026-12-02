// Regras do lembrete diário. Lógica pura, sem Android.
package io.github.lhpalma.flashcards.core

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Quanto tempo depois do horário ainda vale avisar (se o aparelho estava desligado, por exemplo). */
const val REMINDER_LATE_MS = 3 * 60 * MIN

/** Quanto antes do horário a tarefa pode rodar e já avisar (o Android adianta ou atrasa um pouco). */
const val REMINDER_EARLY_MS = 15 * MIN

private fun todayAt(now: Long, hour: Int, minute: Int): Long {
    val z = ZoneId.systemDefault()
    return Instant.ofEpochMilli(now).atZone(z).toLocalDate().atTime(LocalTime.of(hour, minute)).atZone(z).toInstant().toEpochMilli()
}

/** Próxima vez que o horário escolhido acontece: hoje, se ainda não passou; senão, amanhã. */
fun nextReminderAt(now: Long, hour: Int, minute: Int): Long {
    val today = todayAt(now, hour, minute)
    if (today > now) return today
    val z = ZoneId.systemDefault()
    return Instant.ofEpochMilli(today).atZone(z).plusDays(1).toInstant().toEpochMilli()
}

/** Está perto o bastante do horário escolhido para avisar agora? Evita uma notificação de madrugada. */
fun shouldNotifyNow(now: Long, hour: Int, minute: Int): Boolean {
    val target = todayAt(now, hour, minute)
    return now >= target - REMINDER_EARLY_MS && now <= target + REMINDER_LATE_MS
}

fun reminderText(todo: Int): String = if (todo == 1) "1 ficha para revisar hoje" else "$todo fichas para revisar hoje"

/** "08:05". */
fun clockText(hour: Int, minute: Int): String = "%02d:%02d".format(hour, minute)
