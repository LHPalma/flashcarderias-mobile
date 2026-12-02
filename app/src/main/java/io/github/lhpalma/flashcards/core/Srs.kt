// Repetição espaçada, inspirada no SM-2 / Anki. Funções puras, sem acesso a banco.
package io.github.lhpalma.flashcards.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.roundToInt

/** 1 = Errei, 2 = Difícil, 3 = Bom, 4 = Fácil. */
typealias Grade = Int

@Serializable
enum class CardState {
    @SerialName("new") NEW,
    @SerialName("learning") LEARNING,
    @SerialName("review") REVIEW,
}

/**
 * Como uma ficha NOVA aprende:
 * - rápido: um "Bom" já manda a ficha para 1 dia;
 * - rigoroso: a ficha passa por dois passos (1 min e 10 min), como no Anki, e só vai para dias depois
 *   de dois acertos. Pede mais provas de que você lembrou, e repete mais.
 */
@Serializable
enum class LearningMode {
    @SerialName("fast") FAST,
    @SerialName("strict") STRICT,
}

/** O que importa para escolher a próxima ficha da sessão. */
interface Scheduled {
    val state: CardState
    val due: Long
}

/** Campos de agendamento de uma ficha. */
data class Srs(
    override val state: CardState,
    val ease: Double, // fator de facilidade
    val interval: Int, // dias (cartões em revisão)
    val reps: Int, // vezes que graduou para revisão
    val lapses: Int,
    override val due: Long, // timestamp em ms
    val step: Int = 0, // passo atual do aprendizado no modo rigoroso
    val stability: Double = 0.0, // FSRS: estabilidade em dias (0 = sem memória do FSRS ainda)
    val difficulty: Double = 0.0, // FSRS: dificuldade de 1 a 10
    val lastReview: Long = 0, // quando foi a última resposta (0 = nunca)
) : Scheduled

const val MIN = 60_000L
const val DAY_MS = 86_400_000L
const val DEFAULT_EASE = 2.5
const val MIN_EASE = 1.3
val GRADES: List<Grade> = listOf(1, 2, 3, 4)
val GRADE_LABEL = mapOf(1 to "Errei", 2 to "Difícil", 3 to "Bom", 4 to "Fácil")

private const val LEARN_AGAIN = 1 * MIN
private const val LEARN_HARD = 6 * MIN // aproximação do que o Anki faz com os passos de 1 e 10 min
private const val LAPSE_STEP = 10 * MIN
private val STRICT_STEPS = listOf(1 * MIN, 10 * MIN) // passos de uma ficha nova no modo rigoroso

private fun zone(): ZoneId = ZoneId.systemDefault()

fun startOfDay(t: Long): Long {
    val z = zone()
    return Instant.ofEpochMilli(t).atZone(z).toLocalDate().atStartOfDay(z).toInstant().toEpochMilli()
}

fun addDays(t: Long, n: Int): Long {
    val z = zone()
    return Instant.ofEpochMilli(t).atZone(z).toLocalDate().plusDays(n.toLong()).atStartOfDay(z).toInstant().toEpochMilli()
}

fun endOfDay(t: Long): Long = addDays(t, 1) - 1

fun newSrs(now: Long): Srs = Srs(CardState.NEW, DEFAULT_EASE, 0, 0, 0, now, 0)

/** Calcula o novo estado do cartão depois de uma resposta. */
fun schedule(c: Srs, grade: Grade, now: Long, mode: LearningMode = LearningMode.FAST): Srs {
    if (c.state != CardState.REVIEW) {
        // Cartão novo ou em (re)aprendizado. Quem está reaprendendo depois de um lapso tem um passo só.
        val relearning = c.reps > 0
        val strict = mode == LearningMode.STRICT && !relearning
        val step = c.step

        if (grade == 1) return c.copy(state = CardState.LEARNING, step = 0, due = now + LEARN_AGAIN)
        if (grade == 2) {
            // Difícil repete o passo em que está (no primeiro, 6 min; no segundo, 10 min).
            val wait = if (strict && step > 0) STRICT_STEPS[minOf(step, STRICT_STEPS.size - 1)] else LEARN_HARD
            return c.copy(state = CardState.LEARNING, due = now + wait)
        }
        if (grade == 3 && strict && step + 1 < STRICT_STEPS.size) {
            return c.copy(state = CardState.LEARNING, step = step + 1, due = now + STRICT_STEPS[step + 1])
        }
        val interval = if (grade == 3) {
            if (relearning) max(1, c.interval) else 1
        } else {
            if (relearning) max(c.interval + 1, (c.interval * 1.5).roundToInt()) else 4
        }
        return c.copy(state = CardState.REVIEW, step = 0, interval = interval, reps = c.reps + 1, due = addDays(now, interval))
    }

    // Cartão em revisão.
    if (grade == 1) {
        return c.copy(
            state = CardState.LEARNING,
            step = 0,
            ease = max(MIN_EASE, c.ease - 0.2),
            lapses = c.lapses + 1,
            interval = max(1, (c.interval * 0.5).roundToInt()),
            due = now + LAPSE_STEP,
        )
    }
    // Os prazos sempre crescem na ordem Difícil < Bom < Fácil. Sem isso, com intervalos curtos
    // (1 dia, por exemplo) o arredondamento fazia Bom e Fácil mostrarem o mesmo número.
    val hard = max(c.interval + 1, (c.interval * 1.2).roundToInt())
    val good = max(hard + 1, (c.interval * c.ease).roundToInt())
    val easy = max(good + 1, (c.interval * c.ease * 1.3).roundToInt())
    var ease = c.ease
    val interval = when (grade) {
        2 -> { ease = max(MIN_EASE, ease - 0.15); hard }
        3 -> good
        else -> { ease += 0.15; easy }
    }
    return c.copy(state = CardState.REVIEW, ease = ease, interval = interval, due = addDays(now, interval))
}

/** Texto curto do intervalo que o botão vai gerar: "1 min", "3 d", "2 meses". */
fun formatDue(due: Long, now: Long): String {
    val diff = due - now
    if (diff < 60 * MIN) return "${max(1, (diff.toDouble() / MIN).roundToInt())} min"
    val days = ((startOfDay(due) - startOfDay(now)).toDouble() / DAY_MS).roundToInt()
    if (days < 1) return "${(diff.toDouble() / (60 * MIN)).roundToInt()} h"
    if (days < 30) return "$days d"
    if (days < 365) {
        val m = (days / 30.0).roundToInt()
        return "$m ${if (m == 1) "mês" else "meses"}"
    }
    val y = (days / 365.0 * 10).roundToInt() / 10.0
    val text = if (y % 1.0 == 0.0) y.toInt().toString() else y.toString().replace('.', ',')
    return "$text ${if (y == 1.0) "ano" else "anos"}"
}

/**
 * "Acertei, mas chutei": um Bom ou Fácil de chute agenda como Difícil, para a ficha voltar mais cedo.
 * Errei e Difícil não mudam.
 */
fun effectiveGrade(grade: Grade, guessed: Boolean): Grade = if (guessed && grade >= 3) 2 else grade

fun previewLabels(c: Srs, now: Long, mode: LearningMode = LearningMode.FAST, guessed: Boolean = false): Map<Grade, String> =
    GRADES.associateWith { formatDue(schedule(c, effectiveGrade(it, guessed), now, mode).due, now) }

/** O cartão deve aparecer agora? Aprendizado conta por horário; revisão, por dia. */
fun isDue(c: Scheduled, now: Long): Boolean = when (c.state) {
    CardState.NEW -> false
    CardState.LEARNING -> c.due <= now
    CardState.REVIEW -> c.due <= endOfDay(now)
}
