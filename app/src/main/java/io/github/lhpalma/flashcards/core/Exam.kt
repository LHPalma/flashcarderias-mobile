// Modo prova: revisar tudo antes de uma data. Lógica pura, sem banco.
package io.github.lhpalma.flashcards.core

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

/** Dias de hoje até o dia da prova (0 = é hoje; negativo = já passou). */
fun daysUntil(now: Long, exam: Long): Int {
    val z = ZoneId.systemDefault()
    return ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(z).toLocalDate(), Instant.ofEpochMilli(exam).atZone(z).toLocalDate()).toInt()
}

/**
 * Prazo da próxima revisão com prova marcada: se cairia no dia da prova ou depois, fica para no máximo metade dos
 * dias que faltam (pelo menos 1). Assim as revisões vão apertando perto da data e nenhuma ficha passa da prova sem
 * ser vista. Com a prova amanhã, hoje ou já passada, vale o prazo normal.
 */
fun capForExam(due: Long, now: Long, exam: Long?): Long {
    if (exam == null) return due
    val left = daysUntil(now, exam)
    if (left <= 1 || due < startOfDay(exam)) return due
    return minOf(due, addDays(now, maxOf(1, left / 2)))
}

/**
 * Limite de fichas novas por dia num deck com prova: o bastante para ver todas as [remainingNew] até a véspera,
 * e nunca menos que o limite normal [base]. Sem prova (ou com a prova hoje ou passada), vale [base].
 */
fun examNewBudget(base: Int, remainingNew: Int, now: Long, exam: Long?): Int {
    if (exam == null) return base
    val left = daysUntil(now, exam)
    if (left <= 0) return base
    return maxOf(base, ceil(remainingNew.toDouble() / left).toInt())
}

/**
 * Ao marcar a prova, as revisões que cairiam no dia da prova ou depois são espalhadas pelos dias que faltam
 * (de hoje até a véspera), em rodízio, na ordem em que venceriam. Devolve o novo prazo de cada uma (mesma ordem).
 */
fun spreadBeforeExam(dues: List<Long>, now: Long, exam: Long): List<Long> {
    val left = daysUntil(now, exam)
    if (left <= 0) return dues
    val examDay = startOfDay(exam)
    val late = dues.withIndex().filter { it.value >= examDay }.sortedBy { it.value }
    val out = dues.toMutableList()
    late.forEachIndexed { i, (index, _) -> out[index] = addDays(now, i % left) }
    return out
}
