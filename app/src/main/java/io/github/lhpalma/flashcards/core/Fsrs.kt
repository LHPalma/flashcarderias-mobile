// FSRS-6 (Free Spaced Repetition Scheduler), o algoritmo do Anki moderno. Lógica pura, sem banco.
// Fórmulas e parâmetros padrão conferidos com a implementação de referência (open-spaced-repetition/py-fsrs).
package io.github.lhpalma.flashcards.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

@Serializable
enum class Algorithm {
    /** O agendamento original do app, inspirado no SM-2. */
    @SerialName("classic") CLASSIC,

    /** FSRS: estima a chance de lembrar cada ficha e agenda para a meta de retenção. */
    @SerialName("fsrs") FSRS,
}

/** Memória de uma ficha no FSRS: estabilidade (em dias) e dificuldade (1 a 10). */
data class Memory(val stability: Double, val difficulty: Double)

object Fsrs {
    /** Parâmetros padrão do FSRS-6. */
    val W = doubleArrayOf(
        0.212, 1.2931, 2.3065, 8.2956, 6.4133, 0.8334, 3.0194, 0.001, 1.8722, 0.1666, 0.796,
        1.4835, 0.0614, 0.2629, 1.6483, 0.6014, 1.8729, 0.5425, 0.0912, 0.0658, 0.1542,
    )
    private val DECAY = -W[20]
    private val FACTOR = 0.9.pow(1 / DECAY) - 1
    private const val S_MIN = 0.001
    const val MAX_INTERVAL = 36500

    /** Chance de lembrar depois de [elapsedDays] dias, para uma ficha de estabilidade [stability]. */
    fun retrievability(elapsedDays: Double, stability: Double): Double = (1 + FACTOR * elapsedDays / stability).pow(DECAY)

    private fun clampD(d: Double) = d.coerceIn(1.0, 10.0)
    private fun clampS(s: Double) = max(s, S_MIN)

    fun initialStability(g: Grade): Double = clampS(W[g - 1])
    private fun rawInitialDifficulty(g: Grade): Double = W[4] - exp(W[5] * (g - 1)) + 1
    fun initialDifficulty(g: Grade): Double = clampD(rawInitialDifficulty(g))

    fun nextDifficulty(d: Double, g: Grade): Double {
        val delta = -(W[6] * (g - 3))
        val damped = d + (10.0 - d) * delta / 9.0 // amortecimento linear: muda menos perto de 10
        return clampD(W[7] * rawInitialDifficulty(4) + (1 - W[7]) * damped) // reversão à média
    }

    /** Revisão no mesmo dia (passos de aprendizado). */
    fun shortTermStability(s: Double, g: Grade): Double {
        var inc = exp(W[17] * (g - 3 + W[18])) * s.pow(-W[19])
        if (g >= 2) inc = max(inc, 1.0)
        return clampS(s * inc)
    }

    private fun forgetStability(d: Double, s: Double, r: Double): Double = min(
        W[11] * d.pow(-W[12]) * ((s + 1).pow(W[13]) - 1) * exp((1 - r) * W[14]),
        s / exp(W[17] * W[18]),
    )

    private fun recallStability(d: Double, s: Double, r: Double, g: Grade): Double {
        val hard = if (g == 2) W[15] else 1.0
        val easy = if (g == 4) W[16] else 1.0
        return s * (1 + exp(W[8]) * (11 - d) * s.pow(-W[9]) * (exp((1 - r) * W[10]) - 1) * hard * easy)
    }

    /**
     * Memória depois de uma resposta. Sem memória ainda: a inicial da nota. Menos de 1 dia desde a última resposta:
     * a regra de curto prazo. Senão: estabilidade de quem lembrou (ou esqueceu), pela chance de lembrar de agora.
     */
    fun next(mem: Memory?, g: Grade, elapsedDays: Int?): Memory {
        if (mem == null) return Memory(initialStability(g), initialDifficulty(g))
        if (elapsedDays != null && elapsedDays < 1) return Memory(shortTermStability(mem.stability, g), nextDifficulty(mem.difficulty, g))
        val r = retrievability((elapsedDays ?: 0).toDouble(), mem.stability)
        val s = clampS(if (g == 1) forgetStability(mem.difficulty, mem.stability, r) else recallStability(mem.difficulty, mem.stability, r, g))
        return Memory(s, nextDifficulty(mem.difficulty, g))
    }

    /** Intervalo (em dias) para a chance de lembrar cair até a [retention] desejada. */
    fun interval(stability: Double, retention: Double): Int {
        val i = (stability / FACTOR * (retention.pow(1 / DECAY) - 1)).roundToInt()
        return i.coerceIn(1, MAX_INTERVAL)
    }
}

/** Dias inteiros desde a última resposta (nulo se nunca respondida), como no FSRS de referência. */
fun elapsedDays(lastReview: Long, now: Long): Int? = if (lastReview <= 0) null else max(0, floor((now - lastReview).toDouble() / DAY_MS).toInt())

/**
 * Memória aproximada para uma ficha que já está em revisão mas nunca passou pelo FSRS e não tem histórico (por
 * exemplo, importada de um backup do app web): a estabilidade vira o intervalo atual e a dificuldade sai da facilidade.
 */
fun memoryFromClassic(c: Srs): Memory =
    Memory(max(1.0, c.interval.toDouble()), (5 - (c.ease - DEFAULT_EASE) * 3.3).coerceIn(1.0, 10.0))

/**
 * Agenda com o FSRS. Os passos de aprendizado (minutos), os lapsos e o modo rápido/rigoroso seguem a mesma regra do
 * agendamento clássico; o FSRS decide a memória da ficha e o intervalo em dias de quem vai (ou volta) para revisão.
 * Difícil < Bom < Fácil sempre, como no clássico.
 */
fun scheduleFsrs(c: Srs, grade: Grade, now: Long, mode: LearningMode, retention: Double): Srs {
    val mem = when {
        c.stability > 0 && c.difficulty > 0 -> Memory(c.stability, c.difficulty)
        c.state == CardState.NEW -> null
        else -> memoryFromClassic(c)
    }
    val elapsed = elapsedDays(c.lastReview, now)
    fun memAfter(g: Grade) = Fsrs.next(mem, g, elapsed)
    val m = memAfter(grade)
    val classic = schedule(c, grade, now, mode)
    if (classic.state != CardState.REVIEW) {
        return classic.copy(stability = m.stability, difficulty = m.difficulty, lastReview = now)
    }
    var interval = Fsrs.interval(m.stability, retention)
    // Só em revisão os três botões dão dias: mantém a ordem Difícil < Bom < Fácil.
    if (c.state == CardState.REVIEW && grade >= 3) {
        val hard = Fsrs.interval(memAfter(2).stability, retention)
        val good = if (grade == 4) max(hard + 1, Fsrs.interval(memAfter(3).stability, retention)) else hard
        interval = max(interval, (if (grade == 3) hard else good) + 1)
    }
    interval = interval.coerceAtMost(Fsrs.MAX_INTERVAL)
    return classic.copy(
        interval = interval, due = addDays(now, interval),
        stability = m.stability, difficulty = m.difficulty, lastReview = now,
    )
}

/** Chance de lembrar a ficha agora (0 a 1), ou nulo se ela ainda não tem memória do FSRS. */
fun recallChance(c: Srs, now: Long): Double? {
    if (c.stability <= 0 || c.lastReview <= 0 || c.state == CardState.NEW) return null
    return Fsrs.retrievability((elapsedDays(c.lastReview, now) ?: 0).toDouble(), c.stability)
}

/**
 * Reconstrói o estado de uma ficha repassando o histórico dela (respostas em ordem, com chute já considerado) pelo
 * FSRS. Serve para ligar o FSRS sem jogar fora o que você já estudou.
 */
fun replayFsrs(answers: List<Pair<Long, Grade>>, mode: LearningMode, retention: Double): Srs? {
    if (answers.isEmpty()) return null
    var c = newSrs(answers.first().first)
    for ((ts, g) in answers.sortedBy { it.first }) c = scheduleFsrs(c, g, ts, mode, retention)
    return c
}

/** Configuração do agendamento: algoritmo, modo de aprendizado e meta de retenção (só no FSRS). */
data class SchedulerConfig(
    val mode: LearningMode = LearningMode.FAST,
    val algorithm: Algorithm = Algorithm.CLASSIC,
    val retention: Double = 0.9,
) {
    fun next(c: Srs, grade: Grade, now: Long): Srs =
        if (algorithm == Algorithm.FSRS) scheduleFsrs(c, grade, now, mode, retention) else schedule(c, grade, now, mode)

    fun labels(c: Srs, now: Long, guessed: Boolean = false): Map<Grade, String> =
        GRADES.associateWith { formatDue(next(c, effectiveGrade(it, guessed), now).due, now) }
}
