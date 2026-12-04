// Montagem da fila de estudo. Lógica pura, sem banco.
package io.github.lhpalma.flashcards.core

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
