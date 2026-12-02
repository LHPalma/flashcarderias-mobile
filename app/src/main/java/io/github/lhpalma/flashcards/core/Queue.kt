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
