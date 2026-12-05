// Importa e exporta o formato de texto do Anki (campos separados por tab).
package io.github.lhpalma.flashcards.core

/** [explanation] vem de uma terceira coluna, quando o arquivo põe as tags na quarta (`#tags column:4`). */
data class ParsedCard(val front: String, val back: String, val tags: List<String>, val explanation: String = "")

data class ParsedDeck(
    val deckName: String?, // último trecho do nome ("Livros::Psicologia::Meu Livro" → "Meu Livro")
    val deckPath: List<String>?, // nome completo separado por "::": grupos e depois o deck
    val cards: List<ParsedCard>,
)

private val BR = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
private val BLOCK_END = Regex("</(div|p|li)>", RegexOption.IGNORE_CASE)
private val TAG = Regex("<[^>]+>")
private val MANY_NL = Regex("\n{3,}")
private val HEADER = Regex("^#(\\w[\\w ]*):(.*)$")
private val SPACES = Regex("\\s+")

private val IMG = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
private fun attr(tag: String, name: String): String? =
    Regex("""\b$name\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE).find(tag)
        ?.let { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() } }

/** `<img src="a.jpg" alt="x">`, como o Anki exporta, vira `![x](a.jpg)`, o formato de imagem das fichas. */
fun imgTagsToMarkdown(s: String): String = IMG.replace(s) { m ->
    val src = attr(m.value, "src") ?: return@replace ""
    val alt = htmlToText(attr(m.value, "alt") ?: "")
    // Um nome que não é de arquivo simples (com pasta, espaço, endereço da web) não teria como ser achado no app.
    // A imagem já ocupa a linha dela no estudo, mesmo no meio de um parágrafo: não precisa de quebra de linha em volta.
    if (isMediaName(src)) imageMarkdown(src, alt) else if (alt.isEmpty()) "[imagem]" else "[imagem: $alt]"
}

/**
 * Troca os nomes de arquivo das imagens citadas no texto (em `src="…"` e em `](…)`) pelos de [names]: ao importar um
 * `.zip`, cada imagem ganha o nome com que foi guardada no app.
 */
fun renameMediaRefs(text: String, names: Map<String, String>): String {
    if (names.isEmpty()) return text
    val src = Regex("""(\bsrc\s*=\s*)(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
    val md = Regex("""(!\[[^\]\n]*]\()([^)\n]+)\)""")
    return md.replace(src.replace(text) { m ->
        val old = m.groupValues[2].ifEmpty { m.groupValues[3] }
        names[old]?.let { "${m.groupValues[1]}\"$it\"" } ?: m.value
    }) { m -> names[m.groupValues[2]]?.let { "${m.groupValues[1]}$it)" } ?: m.value }
}

/** Converte o HTML simples que o Anki exporta em texto puro. Imagens viram `![descrição](arquivo)`. */
fun htmlToText(s: String): String =
    imgTagsToMarkdown(s).replace(BR, "\n")
        .replace(BLOCK_END, "\n")
        .replace(TAG, "")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&amp;", "&")
        .replace(MANY_NL, "\n\n")
        .trim()

private fun splitTags(s: String): List<String> = s.trim().split(SPACES).filter { it.isNotEmpty() }

fun parseAnki(text: String): ParsedDeck {
    val cards = mutableListOf<ParsedCard>()
    var deckName: String? = null
    var deckPath: List<String>? = null
    var tagCol = 3
    var html = false
    var sep = "\t"

    for (raw in text.removePrefix("\uFEFF").replace("\r", "").split("\n")) {
        if (raw.isBlank()) continue
        if (raw.startsWith("#")) {
            val m = HEADER.find(raw) ?: continue
            val key = m.groupValues[1].lowercase()
            val value = m.groupValues[2].trim()
            when (key) {
                "deck" -> {
                    val parts = value.split("::").map { it.trim() }.filter { it.isNotEmpty() }
                    deckPath = parts.ifEmpty { null }
                    deckName = parts.lastOrNull() ?: value
                }
                "tags column" -> tagCol = value.toIntOrNull()?.takeIf { it != 0 } ?: 3
                "html" -> html = value == "true"
                "separator" -> when (value) {
                    "comma" -> sep = ","
                    "semicolon" -> sep = ";"
                    "tab" -> sep = "\t"
                }
            }
            continue
        }
        val f = raw.split(sep)
        if (f.size < 2) continue
        fun clean(s: String) = if (html) htmlToText(s) else s.trim()
        val front = clean(f[0])
        val back = clean(f[1])
        if (front.isEmpty() || back.isEmpty()) continue
        val explanation = if (tagCol >= 4) clean(f.getOrNull(2) ?: "") else ""
        cards.add(ParsedCard(front, back, splitTags(f.getOrNull(tagCol - 1) ?: ""), explanation))
    }
    return ParsedDeck(deckName, deckPath, cards)
}

/**
 * [deckName] pode ser o caminho completo ("Livros::Meu Livro") para manter os grupos ao exportar.
 * Se alguma ficha tem explicação, ela vai numa terceira coluna e as tags passam para a quarta
 * (o cabeçalho `#tags column:4` avisa o Anki e o app web, que continuam lendo as tags certas).
 */
fun toAnki(deckName: String, cards: List<ParsedCard>): String {
    fun cell(s: String) = imagesToImgTags(escapeDiagrams(s)).replace("\t", " ").replace(Regex("\r?\n"), "<br>")
    val withExplanation = cards.any { it.explanation.isNotBlank() }
    val head = listOf("#separator:tab", "#html:true", "#deck:$deckName", "#tags column:${if (withExplanation) 4 else 3}")
    val rows = cards.map {
        val cols = if (withExplanation) listOf(cell(it.front), cell(it.back), cell(it.explanation), it.tags.joinToString(" "))
        else listOf(cell(it.front), cell(it.back), it.tags.joinToString(" "))
        cols.joinToString("\t")
    }
    return (head + rows).joinToString("\n") + "\n"
}

/** Nome de arquivo simples a partir do nome do deck. */
fun slug(s: String): String {
    val plain = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("[\\u0300-\\u036f]"), "")
    return plain.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "deck" }
}
