// Estatísticas para entender o próprio estudo: retenção, previsão de carga e tempo. Lógica pura, sem banco.
package io.github.lhpalma.flashcards.core

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** Uma resposta do histórico, reduzida ao que as estatísticas usam. */
data class Answer(
    val cardId: Long,
    val deckId: Long,
    val ts: Long,
    val grade: Int,
    val wasNew: Boolean,
    val durationMs: Int = 0,
    val guessed: Boolean = false,
    val unknown: Boolean = false,
)

/** Os erros de um período, separados: [forgot] (tentou lembrar e errou) e [neverKnew] ("Não sei"). */
data class Misses(
    val forgot: Int,
    val neverKnew: Int,
    val topNeverKnew: List<Pair<Long, Int>>, // fichas com mais "Não sei": cardId → vezes
)

/** Separa "esqueci" de "nunca soube". Um "Não sei" conta uma vez por ficha e por dia, como na retenção. */
fun misses(answers: List<Answer>, top: Int = 5): Misses {
    val firstOfDay = answers.groupBy { it.cardId to dayKey(it.ts) }.map { (_, l) -> l.minBy { it.ts } }
    val unknown = firstOfDay.filter { it.unknown }
    return Misses(
        forgot = firstOfDay.count { it.grade == 1 && !it.unknown && !it.wasNew },
        neverKnew = unknown.size,
        topNeverKnew = unknown.groupingBy { it.cardId }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<Long, Int>> { it.value }.thenBy { it.key })
            .take(top).map { it.key to it.value },
    )
}

data class Retention(val passed: Int, val total: Int) {
    val pct: Int get() = if (total == 0) 0 else (passed * 100.0 / total).roundToInt()
}

/**
 * As respostas que medem a retenção de verdade: só fichas já aprendidas (não a primeira vez que a ficha aparece) e
 * só a primeira resposta do dia de cada ficha. As repetições do mesmo dia (errou e a ficha voltou em 1 min) diriam
 * mais sobre o aprendizado do que sobre lembrar depois de um tempo.
 */
fun retentionAnswers(answers: List<Answer>): List<Answer> =
    answers.filter { !it.wasNew }
        .groupBy { it.cardId to dayKey(it.ts) }
        .map { (_, list) -> list.minBy { it.ts } }

/** "Difícil" conta como acerto (você lembrou, com esforço), como no Anki. Um acerto de chute não conta. */
private fun passed(a: Answer) = a.grade >= 2 && !a.guessed

/** Retenção agrupada por uma chave (deck, tag...). Uma resposta pode cair em várias chaves (uma ficha com duas tags). */
fun retentionBy(answers: List<Answer>, keys: (Answer) -> Collection<String>): Map<String, Retention> {
    val acc = HashMap<String, IntArray>()
    for (a in retentionAnswers(answers)) {
        for (k in keys(a)) {
            val v = acc.getOrPut(k) { IntArray(2) }
            if (passed(a)) v[0]++
            v[1]++
        }
    }
    return acc.mapValues { (_, v) -> Retention(v[0], v[1]) }
}

/** Mínimo de respostas para uma tag entrar na lista de "mais fracas" (com menos, a porcentagem engana). */
const val MIN_RETENTION_SAMPLE = 5

/**
 * Revisões previstas por dia, de hoje até [days] − 1 dias à frente. As atrasadas contam em hoje; as que vencem
 * depois do período ficam de fora.
 */
fun forecast(dues: List<Long>, now: Long, days: Int = 30): IntArray {
    val out = IntArray(days)
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    for (due in dues) {
        val d = ChronoUnit.DAYS.between(today, Instant.ofEpochMilli(due).atZone(zone).toLocalDate()).toInt()
        val i = maxOf(0, d)
        if (i < days) out[i]++
    }
    return out
}

/** Teto do tempo de uma resposta: acima disso, provavelmente foi uma pausa, não o tempo de lembrar. */
const val MAX_ANSWER_MS = 60_000

/** Tempo de resposta a gravar: do momento em que a ficha apareceu até a resposta, com teto. */
fun answerDuration(shownAt: Long, now: Long): Int = (now - shownAt).coerceIn(0L, MAX_ANSWER_MS.toLong()).toInt()

data class TimeStats(
    val avgMs: Int, // tempo médio por resposta (só as medidas)
    val slowest: List<Pair<Long, Int>>, // fichas mais lentas: cardId → tempo médio
)

/** Tempo médio por resposta e as fichas mais lentas. Respostas antigas, sem tempo medido, ficam de fora. */
fun timeStats(answers: List<Answer>, top: Int = 5): TimeStats? {
    val timed = answers.filter { it.durationMs > 0 }
    if (timed.isEmpty()) return null
    val slowest = timed.groupBy { it.cardId }
        .mapValues { (_, l) -> l.sumOf { it.durationMs } / l.size }
        .entries.sortedByDescending { it.value }
        .take(top)
        .map { it.key to it.value }
    return TimeStats(timed.sumOf { it.durationMs } / timed.size, slowest)
}

/** "4,2 s", "1 min 5 s". */
fun formatSeconds(ms: Int): String {
    val s = ms / 1000.0
    return if (s < 60) String.format(java.util.Locale.ROOT, "%.1f", s).replace('.', ',') + " s"
    else "${(s / 60).toInt()} min ${(s % 60).roundToInt()} s"
}
