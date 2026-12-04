// Comparação da resposta digitada com o verso da ficha. Lógica pura, sem interface.
package io.github.lhpalma.flashcards.core

import java.text.Normalizer
import java.util.Locale

enum class DiffKind {
    SAME, // igual nas duas
    EXTRA, // você digitou, mas não está na resposta
    MISSING, // está na resposta, mas você não digitou
}

data class DiffPart(val text: String, val kind: DiffKind)

data class AnswerCheck(val parts: List<DiffPart>, val correct: Boolean)

private val SPACES = Regex("\\s+")
private const val MAX_DIFF = 400 // acima disso, compara só se é igual ou não (o diff cresce com o quadrado do tamanho)

/** Tira espaços nas pontas e junta espaços e quebras de linha repetidos num espaço só. */
fun tidyAnswer(s: String): String = s.trim().replace(SPACES, " ")

/** Letra sem acento e minúscula: "Ã" e "a" contam como iguais. */
fun foldChar(c: Char): Char {
    val base = Normalizer.normalize(c.toString(), Normalizer.Form.NFD).firstOrNull() ?: c
    return base.toString().lowercase(Locale.ROOT).firstOrNull() ?: base
}

/**
 * Compara o que foi digitado com a resposta, sem diferenciar maiúsculas, acentos nem espaços extras.
 * Devolve os trechos em ordem: os iguais (com a grafia da resposta), os que sobraram e os que faltaram.
 */
fun compareAnswer(typed: String, expected: String): AnswerCheck {
    val a = tidyAnswer(typed)
    val b = tidyAnswer(expected)
    val fa = a.map(::foldChar)
    val fb = b.map(::foldChar)
    if (fa == fb) return AnswerCheck(listOf(DiffPart(b, DiffKind.SAME)), correct = true)
    if (a.length > MAX_DIFF || b.length > MAX_DIFF) {
        return AnswerCheck(listOfNotNull(a.takeIf { it.isNotEmpty() }?.let { DiffPart(it, DiffKind.EXTRA) }, DiffPart(b, DiffKind.MISSING)), false)
    }

    // Maior subsequência comum: lcs[i][j] = tamanho para a[i..] e b[j..].
    val lcs = Array(a.length + 1) { IntArray(b.length + 1) }
    for (i in a.length - 1 downTo 0) {
        for (j in b.length - 1 downTo 0) {
            lcs[i][j] = if (fa[i] == fb[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
    }
    val parts = mutableListOf<DiffPart>()
    fun add(c: Char, kind: DiffKind) {
        val last = parts.lastOrNull()
        if (last != null && last.kind == kind) parts[parts.size - 1] = DiffPart(last.text + c, kind) else parts.add(DiffPart(c.toString(), kind))
    }
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        when {
            fa[i] == fb[j] -> { add(b[j], DiffKind.SAME); i++; j++ }
            lcs[i + 1][j] >= lcs[i][j + 1] -> { add(a[i], DiffKind.EXTRA); i++ }
            else -> { add(b[j], DiffKind.MISSING); j++ }
        }
    }
    while (i < a.length) add(a[i++], DiffKind.EXTRA)
    while (j < b.length) add(b[j++], DiffKind.MISSING)
    return AnswerCheck(parts, correct = false)
}
