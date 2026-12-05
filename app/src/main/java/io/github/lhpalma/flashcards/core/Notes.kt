// Notas e lacunas: uma nota gera uma ou mais fichas. Lógica pura, sem banco.
package io.github.lhpalma.flashcards.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class NoteType {
    /** Frente e verso; com "invertida", gera também a ficha verso → frente. */
    @SerialName("basic") BASIC,

    /** Texto com lacunas: cada lacuna vira uma ficha. */
    @SerialName("cloze") CLOZE,

    /** Imagem com regiões escondidas ([Occlusion]): cada grupo de regiões vira uma ficha. */
    @SerialName("occlusion") OCCLUSION,
}

/**
 * Uma face gerada pela nota: [ord] identifica a ficha dentro da nota (0 e 1 no básico; o número da lacuna no cloze; o
 * número do grupo de regiões na oclusão).
 */
data class NoteFace(val ord: Int, val front: String, val back: String)

sealed interface ClozePart {
    data class Plain(val text: String) : ClozePart
    data class Hole(val number: Int, val answer: String, val hint: String?) : ClozePart
}

/**
 * Lacuna no formato do Anki, `{{c1::resposta}}` ou `{{c1::resposta::dica}}`, ou no atalho `{{resposta}}`
 * (cada atalho ganha um número próprio em [normalizeCloze]).
 */
private val HOLE = Regex("""\{\{(?:c(\d+)::)?(.+?)(?:::(.+?))?\}\}""", RegexOption.DOT_MATCHES_ALL)

/** O texto tem alguma lacuna? */
fun hasCloze(text: String): Boolean = HOLE.containsMatchIn(text)

/** Troca os atalhos `{{x}}` por `{{cN::x}}`, numerando depois do maior número já usado. */
fun normalizeCloze(text: String): String {
    var next = (HOLE.findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 0) + 1
    return HOLE.replace(text) { m ->
        if (m.groupValues[1].isNotEmpty()) m.value
        else {
            val hint = m.groupValues[3].takeIf { it.isNotEmpty() }?.let { "::$it" } ?: ""
            "{{c${next++}::${m.groupValues[2]}$hint}}"
        }
    }
}

/** O texto em trechos: comuns e lacunas. Espera o texto já normalizado (lacunas numeradas). */
fun parseCloze(text: String): List<ClozePart> {
    val out = mutableListOf<ClozePart>()
    var last = 0
    for (m in HOLE.findAll(text)) {
        if (m.range.first > last) out.add(ClozePart.Plain(text.substring(last, m.range.first)))
        out.add(ClozePart.Hole(m.groupValues[1].toIntOrNull() ?: 0, m.groupValues[2], m.groupValues[3].takeIf { it.isNotEmpty() }))
        last = m.range.last + 1
    }
    if (last < text.length) out.add(ClozePart.Plain(text.substring(last)))
    return out
}

/** Números das lacunas, em ordem. Duas lacunas com o mesmo número viram uma ficha só. */
fun clozeNumbers(text: String): List<Int> = parseCloze(text).filterIsInstance<ClozePart.Hole>().map { it.number }.distinct().sorted()

/**
 * A ficha da lacuna [n], em trechos com destaque: a lacuna [n] aparece como `[...]` (ou `[dica]`) na frente e com a
 * resposta no verso ([reveal]), sempre destacada; as outras lacunas aparecem já respondidas, sem destaque.
 */
fun clozeRender(text: String, n: Int, reveal: Boolean): List<Pair<String, Boolean>> {
    val out = mutableListOf<Pair<String, Boolean>>()
    fun add(s: String, mark: Boolean) {
        val last = out.lastOrNull()
        if (last != null && last.second == mark) out[out.size - 1] = (last.first + s) to mark else out.add(s to mark)
    }
    for (p in parseCloze(text)) {
        when {
            p is ClozePart.Plain -> add(p.text, false)
            p is ClozePart.Hole && p.number == n -> add(if (reveal) p.answer else "[${p.hint ?: "..."}]", true)
            p is ClozePart.Hole -> add(p.answer, false)
        }
    }
    return out
}

/** Resposta da lacuna [n] (para o modo "digitar a resposta"). Lacunas repetidas viram "a / b". */
fun clozeAnswer(text: String, n: Int): String =
    parseCloze(text).filterIsInstance<ClozePart.Hole>().filter { it.number == n }.joinToString(" / ") { it.answer }

/**
 * As fichas que a nota gera, com frente e verso já prontos em texto simples (é o que o app web e o Anki leem).
 * No cloze, o verso traz a resposta entre colchetes e, se houver, o texto extra da nota. Na oclusão, [masks] são as
 * regiões ([Occlusion]).
 */
fun noteFaces(type: NoteType, front: String, back: String, reverse: Boolean, masks: String = ""): List<NoteFace> = when (type) {
    NoteType.OCCLUSION -> occlusionFaces(front, back, Occlusion.parse(masks))
    NoteType.BASIC -> listOfNotNull(NoteFace(0, front, back), if (reverse) NoteFace(1, back, front) else null)
    NoteType.CLOZE -> clozeNumbers(front).map { n ->
        val answerShown = parseCloze(front).joinToString("") { p ->
            when {
                p is ClozePart.Plain -> p.text
                p is ClozePart.Hole && p.number == n -> "[${p.answer}]"
                p is ClozePart.Hole -> p.answer
                else -> ""
            }
        }
        val full = if (back.isNotBlank()) "$answerShown\n\n$back" else answerShown
        NoteFace(n, clozeRender(front, n, reveal = false).joinToString("") { it.first }, full)
    }
}

/**
 * Esconde o trecho de [start] a [end] numa lacuna nova (`{{cN::trecho}}`, com N depois do maior número já usado).
 * Sem trecho selecionado, insere uma lacuna vazia. Devolve o texto novo e onde o cursor deve ficar.
 */
fun wrapCloze(text: String, start: Int, end: Int): Pair<String, Int> {
    val s = start.coerceIn(0, text.length)
    val e = end.coerceIn(s, text.length)
    val n = (clozeNumbers(normalizeCloze(text)).maxOrNull() ?: 0) + 1
    val open = "{{c$n::"
    val inner = text.substring(s, e)
    val out = text.substring(0, s) + open + inner + "}}" + text.substring(e)
    return out to if (inner.isEmpty()) s + open.length else s + open.length + inner.length + 2
}
