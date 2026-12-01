// Quando lembrar de fazer backup. Lógica pura, sem banco, fácil de testar.
package io.github.lhpalma.flashcards.core

import io.github.lhpalma.flashcards.data.BackupState

const val FIRST_REMINDER_DAYS = 7 // quem nunca fez backup é avisado depois de uma semana de estudo
const val REPEAT_REMINDER_DAYS = 14 // depois, a cada duas semanas (se houve estudo novo)
const val SNOOZE_DAYS = 3 // "Depois" silencia o aviso por 3 dias

data class BackupFacts(
    val firstReviewAt: Long?, // primeira revisão já feita
    val reviewsSinceLast: Int, // revisões feitas depois do último backup
)

sealed interface Reminder {
    data object Hidden : Reminder
    data class Show(val never: Boolean, val days: Int) : Reminder
}

/**
 * O que o backup protege é o progresso de estudo, que não dá para recriar (os decks dá para importar de novo).
 * Por isso só avisa quando já existe estudo, e, depois do primeiro backup, só se houve estudo novo desde então.
 */
fun backupReminder(state: BackupState, facts: BackupFacts, now: Long): Reminder {
    val first = facts.firstReviewAt ?: return Reminder.Hidden
    if (state.snoozeUntil != null && state.snoozeUntil > now) return Reminder.Hidden

    val last = state.lastAt
    if (last == null) {
        val days = ((now - first) / DAY_MS).toInt()
        return if (days >= FIRST_REMINDER_DAYS) Reminder.Show(never = true, days = days) else Reminder.Hidden
    }
    val days = ((now - last) / DAY_MS).toInt()
    return if (days >= REPEAT_REMINDER_DAYS && facts.reviewsSinceLast > 0) Reminder.Show(never = false, days = days) else Reminder.Hidden
}

/** "nunca", "hoje", "ontem", "há 5 dias". */
fun ago(ts: Long?, now: Long): String {
    if (ts == null) return "nunca"
    val days = Math.floorDiv(now - ts, DAY_MS)
    return when {
        days <= 0 -> "hoje"
        days == 1L -> "ontem"
        else -> "há $days dias"
    }
}

fun formatBytes(n: Long): String {
    fun one(x: Double) = String.format(java.util.Locale.ROOT, "%.1f", x).replace('.', ',')
    return when {
        n < 1024 -> "$n B"
        n < 1024 * 1024 -> "${Math.round(n / 1024.0)} KB"
        n < 1024L * 1024 * 1024 -> "${one(n / 1024.0 / 1024.0)} MB"
        else -> "${one(n / 1024.0 / 1024.0 / 1024.0)} GB"
    }
}
