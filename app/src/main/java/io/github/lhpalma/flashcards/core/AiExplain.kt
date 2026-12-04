// "Explicar com IA" no modo aprender: o que pedir ao modelo e como limpar a resposta. Lógica pura, sem rede.
package io.github.lhpalma.flashcards.core

/** Teto da explicação guardada na ficha (uma resposta fora do padrão não enche o banco). */
const val AI_EXPLAIN_MAX_CHARS = 1500

val AI_EXPLAIN_SYSTEM = """
Você é um professor paciente. A pessoa está estudando com fichas de repetição espaçada e tocou em "Não sei" numa
ficha: ela não sabe a resposta, ou nunca entendeu. Explique para ela aprender, não só decorar.

Escreva de 3 a 6 frases curtas, em texto corrido, sem títulos nem listas longas: o que a resposta significa, por que
ela é assim e, quando ajudar, um exemplo concreto ou um jeito de lembrar. Comece direto pela explicação, sem repetir a
pergunta e sem saudações. Escreva no idioma da ficha. Fórmulas em LaTeX, entre \( e \) (o app desenha). Não use
Markdown (asteriscos, cerquilhas). Se a ficha parecer errada ou ambígua, diga isso numa frase no final.
""".trimIndent()

/** O pedido: a ficha como a pessoa a vê no estudo, com o deck e as tags de contexto. */
fun explainRequest(front: String, back: String, deck: String?, tags: List<String>): String = buildString {
    append("<ficha>\n")
    if (!deck.isNullOrBlank()) append("Deck: ").append(deck).append('\n')
    if (tags.isNotEmpty()) append("Tags: ").append(tags.joinToString(" ")).append('\n')
    append("Pergunta: ").append(front.trim()).append('\n')
    append("Resposta: ").append(back.trim()).append('\n')
    append("</ficha>\n")
    append("Explique essa resposta para quem não sabia.")
}

/** Limpa a resposta do modelo: tira Markdown que escapou, junta espaços e corta no teto, numa frase inteira. */
fun cleanExplanation(text: String): String {
    var s = text.trim()
        .replace(Regex("""\*\*(.+?)\*\*"""), "$1")
        .replace(Regex("""(?m)^#{1,6}\s+"""), "")
        .replace(Regex("""\n{3,}"""), "\n\n")
    if (s.length > AI_EXPLAIN_MAX_CHARS) {
        val cut = s.take(AI_EXPLAIN_MAX_CHARS)
        val end = cut.lastIndexOfAny(charArrayOf('.', '!', '?'))
        s = if (end > AI_EXPLAIN_MAX_CHARS / 2) cut.take(end + 1) else cut.trimEnd() + "…"
    }
    return s
}
