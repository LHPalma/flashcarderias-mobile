// Imagens nas fichas: onde estão no texto e como o texto fica sem elas. Lógica pura, sem Android.
package io.github.lhpalma.flashcards.core

/**
 * Imagem no texto da ficha, no formato do Markdown: `![texto alternativo](arquivo.jpg)`. O arquivo é só um nome
 * (letras, números, ponto, hífen e sublinhado), guardado na pasta de imagens do app: nada de caminhos.
 */
private const val NAME = """[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}\.(?:jpg|jpeg|png|webp|gif)"""
private val IMAGE = Regex("""!\[([^\]\n]*)]\(($NAME)\)""", RegexOption.IGNORE_CASE)
private val MEDIA_NAME = Regex(NAME, RegexOption.IGNORE_CASE)

/** O nome é de um arquivo de imagem válido (sem caminho)? */
fun isMediaName(name: String): Boolean = MEDIA_NAME.matches(name)

/** Um pedaço do conteúdo da ficha: texto (com destaques, como em [clozeRender]) ou uma imagem, que ocupa a linha toda. */
sealed interface Block {
    data class Text(val parts: List<Pair<String, Boolean>>) : Block
    data class Image(val file: String, val alt: String, val marked: Boolean) : Block
}

/** Markdown da imagem, pronto para entrar no texto. No texto alternativo, colchetes e quebras de linha viram espaço. */
fun imageMarkdown(file: String, alt: String): String = "![${alt.replace(Regex("""[\[\]\s]+"""), " ").trim()}]($file)"

/** O texto tem alguma imagem? */
fun hasImage(text: String): Boolean = IMAGE.containsMatchIn(text)

/** Nomes dos arquivos de imagem usados no texto. */
fun imageRefs(text: String): Set<String> = IMAGE.findAll(text).map { it.groupValues[2] }.toSet()

/**
 * O conteúdo em blocos: texto e imagens. [parts] são trechos com destaque; uma imagem dentro de um trecho destacado
 * (a resposta de uma lacuna, por exemplo) sai com [Block.Image.marked]. A quebra de linha logo antes e logo depois
 * de uma imagem some, porque a imagem já ocupa a linha dela.
 */
fun blocks(parts: List<Pair<String, Boolean>>): List<Block> {
    val text = parts.joinToString("") { it.first }
    if (!hasImage(text)) return listOf(Block.Text(parts))
    val marked = BooleanArray(text.length)
    var at = 0
    for ((t, mark) in parts) {
        if (mark) marked.fill(true, at, at + t.length)
        at += t.length
    }
    val out = mutableListOf<Block>()
    fun addText(from: Int, to: Int) {
        var s = from
        var e = to
        if (s < e && text[s] == '\n' && out.lastOrNull() is Block.Image) s++
        if (e > s && text[e - 1] == '\n') e--
        if (s >= e || text.substring(s, e).isBlank()) return
        val runs = mutableListOf<Pair<String, Boolean>>()
        var i = s
        while (i < e) {
            var j = i
            while (j < e && marked[j] == marked[i]) j++
            runs.add(text.substring(i, j) to marked[i])
            i = j
        }
        out.add(Block.Text(runs))
    }
    var last = 0
    for (m in IMAGE.findAll(text)) {
        addText(last, m.range.first)
        out.add(Block.Image(m.groupValues[2], m.groupValues[1].trim(), marked[m.range.first]))
        last = m.range.last + 1
    }
    addText(last, text.length)
    return out
}

/** O texto com cada imagem trocada por um rótulo curto (para listas, leitores de tela e a IA). */
fun labelImages(text: String): String = IMAGE.replace(text) { m ->
    val alt = m.groupValues[1].trim()
    if (alt.isEmpty()) "[imagem]" else "[imagem: $alt]"
}

/** O texto sem as imagens (para comparar a resposta digitada). */
fun stripImages(text: String): String = IMAGE.replace(text, "").replace(Regex("""\n{3,}"""), "\n\n").trim()

/** Cada imagem vira `<img src="arquivo" alt="descrição">`, como o Anki guarda (para exportar o deck). */
fun imagesToImgTags(text: String): String = IMAGE.replace(text) { m ->
    val alt = escapeHtml(m.groupValues[1].trim())
    if (alt.isEmpty()) "<img src=\"${m.groupValues[2]}\">" else "<img src=\"${m.groupValues[2]}\" alt=\"$alt\">"
}
