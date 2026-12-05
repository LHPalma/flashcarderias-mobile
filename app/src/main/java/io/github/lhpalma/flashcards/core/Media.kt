// Imagens e diagramas nas fichas: onde estão no texto e como o texto fica sem eles. Lógica pura, sem Android.
package io.github.lhpalma.flashcards.core

/**
 * Imagem no texto da ficha, no formato do Markdown: `![texto alternativo](arquivo.jpg)`. O arquivo é só um nome
 * (letras, números, ponto, hífen e sublinhado), guardado na pasta de imagens do app: nada de caminhos.
 */
private const val NAME = """[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}\.(?:jpg|jpeg|png|webp|gif)"""
private val IMAGE = Regex("""!\[([^\]\n]*)]\(($NAME)\)""", RegexOption.IGNORE_CASE)
private val MEDIA_NAME = Regex(NAME, RegexOption.IGNORE_CASE)

/** Tipos de diagrama, escritos como bloco de código: a linha ` ```dot `, o código e a linha ` ``` `. */
enum class DiagramKind(val label: String, vararg val tags: String) {
    DOT("Graphviz", "dot", "graphviz"),
    MERMAID("Mermaid", "mermaid"),
    SVG("SVG", "svg");

    val tag: String get() = tags[0]

    companion object {
        fun of(tag: String): DiagramKind? = entries.firstOrNull { k -> k.tags.any { it.equals(tag, ignoreCase = true) } }
    }
}

private val FENCE = """```(${DiagramKind.entries.flatMap { it.tags.toList() }.joinToString("|")})[^\S\n]*\n([\s\S]*?)\n[^\S\n]*```"""
private val DIAGRAM = Regex(FENCE, RegexOption.IGNORE_CASE)

/** Imagens e diagramas: grupos 1 e 2 são o tipo e o código do diagrama; 3 e 4, a descrição e o arquivo da imagem. */
private val RICH = Regex("$FENCE|${IMAGE.pattern}", RegexOption.IGNORE_CASE)

/** O nome é de um arquivo de imagem válido (sem caminho)? */
fun isMediaName(name: String): Boolean = MEDIA_NAME.matches(name)

/**
 * Um pedaço do conteúdo da ficha: texto (com destaques, como em [clozeRender]), uma imagem ou um diagrama. Imagens e
 * diagramas ocupam a linha toda.
 */
sealed interface Block {
    data class Text(val parts: List<Pair<String, Boolean>>) : Block
    data class Image(val file: String, val alt: String, val marked: Boolean) : Block
    data class Diagram(val kind: DiagramKind, val source: String, val marked: Boolean) : Block
}

/** Markdown da imagem, pronto para entrar no texto. No texto alternativo, colchetes e quebras de linha viram espaço. */
fun imageMarkdown(file: String, alt: String): String = "![${alt.replace(Regex("""[\[\]\s]+"""), " ").trim()}]($file)"

/** Bloco de código do diagrama, pronto para entrar no texto. */
fun diagramMarkdown(kind: DiagramKind, source: String): String = "```${kind.tag}\n${source.trim('\n')}\n```"

/** O texto tem alguma imagem? */
fun hasImage(text: String): Boolean = IMAGE.containsMatchIn(text)

/** O texto tem algum diagrama? */
fun hasDiagram(text: String): Boolean = DIAGRAM.containsMatchIn(text)

/** O texto tem imagem ou diagrama (algo além de texto e fórmulas)? */
fun hasMedia(text: String): Boolean = RICH.containsMatchIn(text)

/** Nomes dos arquivos de imagem usados no texto. */
fun imageRefs(text: String): Set<String> = IMAGE.findAll(text).map { it.groupValues[2] }.toSet()

/**
 * O conteúdo em blocos: texto, imagens e diagramas. [parts] são trechos com destaque; uma imagem dentro de um trecho
 * destacado (a resposta de uma lacuna, por exemplo) sai com [Block.Image.marked]. A quebra de linha logo antes e logo
 * depois de uma imagem ou diagrama some, porque ele já ocupa a linha dele.
 */
fun blocks(parts: List<Pair<String, Boolean>>): List<Block> {
    val text = parts.joinToString("") { it.first }
    if (!hasMedia(text)) return listOf(Block.Text(parts))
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
        if (s < e && text[s] == '\n' && out.lastOrNull().let { it is Block.Image || it is Block.Diagram }) s++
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
    for (m in RICH.findAll(text)) {
        addText(last, m.range.first)
        val g = m.groupValues
        val kind = DiagramKind.of(g[1])
        out.add(if (kind != null) Block.Diagram(kind, g[2], marked[m.range.first]) else Block.Image(g[4], g[3].trim(), marked[m.range.first]))
        last = m.range.last + 1
    }
    addText(last, text.length)
    return out
}

/**
 * O texto com cada imagem e diagrama trocado por um rótulo curto (para listas e leitores de tela). Com [keepDiagrams],
 * o código dos diagramas fica (a IA entende o código e não vê o desenho).
 */
fun labelMedia(text: String, keepDiagrams: Boolean = false): String = RICH.replace(text) { m ->
    val g = m.groupValues
    val kind = DiagramKind.of(g[1])
    when {
        kind != null -> if (keepDiagrams) m.value else "[diagrama]"
        g[3].isBlank() -> "[imagem]"
        else -> "[imagem: ${g[3].trim()}]"
    }
}

/** O texto sem as imagens e os diagramas (para comparar a resposta digitada). */
fun stripMedia(text: String): String = RICH.replace(text, "").replace(Regex("""\n{3,}"""), "\n\n").trim()

/** Cada código de diagrama com `<`, `>` e `&` escapados, para o diagrama sobreviver ao HTML do Anki. */
fun escapeDiagrams(text: String): String = DIAGRAM.replace(text) { escapeHtml(it.value) }

/** Cada imagem vira `<img src="arquivo" alt="descrição">`, como o Anki guarda (para exportar o deck). */
fun imagesToImgTags(text: String): String = IMAGE.replace(text) { m ->
    val alt = escapeHtml(m.groupValues[1].trim())
    if (alt.isEmpty()) "<img src=\"${m.groupValues[2]}\">" else "<img src=\"${m.groupValues[2]}\" alt=\"$alt\">"
}
