// Montagem da fila de estudo. Lógica pura, sem banco.
package io.github.lhpalma.flashcards.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId

/** Ordem das fichas novas. */
@Serializable
enum class NewOrder {
    /** Embaralhadas (a ordem muda a cada dia). */
    @SerialName("random") RANDOM,

    /** Na ordem do deck, como foram criadas ou importadas (bom para decks em ordem didática). */
    @SerialName("added") ADDED,
}

/** O dia de [t] no fuso do aparelho, contado em dias desde 1970. */
fun dayNumber(t: Long): Long = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

/**
 * Embaralha com uma ordem que só muda de um dia para o outro: sair e entrar de novo na sessão, no mesmo dia, mantém
 * a ordem; no dia seguinte, as mesmas fichas vêm em outra ordem. Não depende da ordem de entrada.
 */
fun <T> dailyShuffle(items: List<T>, day: Long, idOf: (T) -> Long): List<T> =
    items.sortedWith(compareBy<T> { mix(day * GOLDEN + idOf(it)) }.thenBy { idOf(it) })

private const val GOLDEN = -0x61c8864680b583ebL // 0x9E3779B97F4A7C15

/** Mistura de bits do SplitMix64: números vizinhos (ids, dias) viram valores sem relação entre si. */
private fun mix(x: Long): Long {
    var z = x
    z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
    z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
    return z xor (z ushr 31)
}

/** Progresso de um treino, guardado como "dia:id,id,...". Só vale no mesmo dia; de outro dia, começa do zero. */
fun parsePracticeDone(raw: String?, today: Long): Set<Long> {
    val (day, ids) = raw?.split(':', limit = 2)?.takeIf { it.size == 2 } ?: return emptySet()
    if (day.toLongOrNull() != today) return emptySet()
    return ids.split(',').mapNotNull { it.toLongOrNull() }.toSet()
}

fun formatPracticeDone(today: Long, done: Set<Long>): String = "$today:" + done.sorted().joinToString(",")

/**
 * Intercala listas em rodízio: o primeiro de cada uma, depois o segundo de cada uma, e assim por diante.
 * Quando uma lista acaba, as outras seguem. Estudar assuntos misturados ajuda a distinguir conceitos parecidos.
 */
fun <T> interleave(lists: List<List<T>>): List<T> {
    val out = ArrayList<T>(lists.sumOf { it.size })
    val longest = lists.maxOfOrNull { it.size } ?: 0
    for (i in 0 until longest) {
        for (list in lists) if (i < list.size) out.add(list[i])
    }
    return out
}

/** Agrupa por deck (em ordem de id do deck, para a fila ser previsível) e intercala os decks. */
fun <T> interleaveBy(items: List<T>, deckOf: (T) -> Long): List<T> =
    interleave(items.groupBy(deckOf).toSortedMap().values.toList())

/**
 * A partir de quantos erros uma ficha vira "problemática". Ficha que você erra sempre quase sempre está mal
 * formulada (grande demais, ambígua, misturando dois conceitos): vale reescrever ou dividir.
 */
const val LEECH_LAPSES = 6

fun isLeech(lapses: Int): Boolean = lapses >= LEECH_LAPSES

/** Tipo de sessão de estudo. As de treino não mudam o agendamento nem entram no histórico. */
enum class StudyMode(val route: String, val label: String) {
    /** As fichas de hoje, com agendamento normal. */
    DUE("due", "Estudando"),

    /** Só as fichas que você errou hoje, para repassar. */
    MISSED("missed", "Erradas hoje"),

    /** Todas as fichas (por exemplo, antes de uma prova). */
    CRAM("cram", "Revisão rápida");

    val practice: Boolean get() = this != DUE

    companion object {
        fun fromRoute(s: String?): StudyMode = entries.find { it.route == s } ?: DUE
    }
}

/** No treino, "Errei" manda a ficha para o fim da fila; um acerto a tira da fila. */
fun practiceStep(queue: List<Long>, id: Long, correct: Boolean): List<Long> {
    val rest = queue.filter { it != id }
    return if (correct) rest else rest + id
}

/**
 * Adia as fichas irmãs (da mesma nota): fica só a primeira de cada nota, e nenhuma das notas em [blocked]
 * (as que já têm ficha estudada hoje ou em aprendizado). A ficha invertida e as outras lacunas mostram a resposta
 * da irmã, então estudar as duas no mesmo dia vira reconhecimento, não lembrança. Fichas sem nota passam sempre.
 * [seen] é atualizado, para a mesma regra valer entre listas (revisões e depois novas).
 */
fun <T> skipSiblings(items: List<T>, noteOf: (T) -> Long?, seen: MutableSet<Long>): List<T> =
    items.filter { item -> noteOf(item)?.let { seen.add(it) } ?: true }
