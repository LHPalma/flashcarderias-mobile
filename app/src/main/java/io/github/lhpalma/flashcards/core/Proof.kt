// Demonstrações em passagens: o enunciado e, a cada passagem, a linha certa entre alternativas. Lógica pura, sem Android.
package io.github.lhpalma.flashcards.core

import kotlin.math.roundToInt
import kotlin.random.Random

/** Uma passagem: [answer] é a linha certa, que entra na demonstração; [why] aparece quando se erra. */
data class ProofStep(val question: String, val answer: String, val wrong: List<String>, val why: String = "")

data class ProofText(val statement: String, val steps: List<ProofStep>)

sealed interface ProofParse {
    data class Ok(val proof: ProofText) : ProofParse
    data class Error(val message: String) : ProofParse
}

private class StepDraft(val question: StringBuilder) {
    val answers = mutableListOf<StringBuilder>()
    val wrong = mutableListOf<StringBuilder>()
    var why: StringBuilder? = null
}

private val MARKER = Regex("""^([#+\-?])(?:[ \t]+|$)(.*)$""")

/** Há uma fórmula em destaque ou um bloco de código aberto? Dentro deles, "-" e "#" não são marcadores. */
private fun isOpen(text: CharSequence): Boolean {
    val formulas = Regex("""(?<!\\)\\\[""").findAll(text).count() - Regex("""(?<!\\)\\]""").findAll(text).count()
    val fences = text.lineSequence().count { it.trimStart().startsWith("```") }
    return formulas > 0 || fences % 2 == 1
}

/**
 * Lê o texto de uma demonstração: o enunciado e, para cada passagem, `# pergunta`, `+ linha certa`, `- linha errada`
 * (uma ou mais) e, se quiser, `? por quê`. Linhas sem marcador continuam o item anterior.
 */
fun parseProof(source: String): ProofParse {
    val statement = StringBuilder()
    val drafts = mutableListOf<StepDraft>()
    var current = statement
    for (line in source.replace("\r\n", "\n").split('\n')) {
        val m = if (isOpen(current)) null else MARKER.find(line)
        val mark = m?.groupValues?.get(1)?.single()
        val step = drafts.lastOrNull()
        if (mark == '#') {
            drafts += StepDraft(StringBuilder(m.groupValues[2]))
            current = drafts.last().question
        } else if (mark != null && step != null) {
            val item = StringBuilder(m.groupValues[2])
            when (mark) {
                '+' -> step.answers += item
                '-' -> step.wrong += item
                else -> step.why = item
            }
            current = item
        } else {
            current.append('\n').append(line)
        }
    }

    val head = statement.toString().trim()
    if (head.isEmpty()) return ProofParse.Error("Comece pelo enunciado, antes da primeira passagem.")
    if (drafts.isEmpty()) return ProofParse.Error("Falta a primeira passagem: uma linha começando com # .")
    val steps = drafts.mapIndexed { i, d ->
        val n = i + 1
        val answers = d.answers.map { it.toString().trim() }.filter { it.isNotEmpty() }
        val wrong = d.wrong.map { it.toString().trim() }.filter { it.isNotEmpty() }
        if (answers.size != 1) return ProofParse.Error("Passagem $n: precisa de exatamente uma linha certa (+).")
        if (wrong.isEmpty()) return ProofParse.Error("Passagem $n: falta uma alternativa errada (-).")
        if ((answers + wrong).toSet().size != wrong.size + 1) return ProofParse.Error("Passagem $n: há alternativas repetidas.")
        ProofStep(d.question.toString().trim(), answers.single(), wrong, d.why?.toString()?.trim().orEmpty())
    }
    return ProofParse.Ok(ProofText(head, steps))
}

/** As alternativas da passagem, embaralhadas: a ordem só muda quando [seed] muda. */
fun proofOptions(step: ProofStep, seed: Long): List<String> = (listOf(step.answer) + step.wrong).shuffled(Random(seed))

/** Passagens erradas (índices a partir de 0), como ficam guardadas no banco: "0,2". */
fun parseMissed(text: String): Set<Int> = text.split(',').mapNotNull { it.trim().toIntOrNull() }.toSortedSet()

fun formatMissed(missed: Set<Int>): String = missed.sorted().joinToString(",")

/**
 * Dias até rever a demonstração inteira, depois de uma tentativa com [missed] das [total] passagens erradas.
 * Sem erro o intervalo cresce bem (3 dias, depois 2,5×); com poucos erros (até um terço) cresce pouco (1 dia, depois
 * 1,2×); com mais que isso, volta no dia seguinte. [interval] é o anterior (0 = primeira vez).
 */
fun nextProofInterval(interval: Int, total: Int, missed: Int): Int {
    val next = when {
        missed == 0 -> if (interval == 0) 3 else (interval * 2.5).roundToInt()
        missed <= maxOf(1, total / 3) -> if (interval == 0) 1 else maxOf(interval + 1, (interval * 1.2).roundToInt())
        else -> 1
    }
    return minOf(next, 365)
}
