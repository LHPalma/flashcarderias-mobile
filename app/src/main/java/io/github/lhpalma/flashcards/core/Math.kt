// Fórmulas LaTeX nas fichas: onde estão e o HTML que o KaTeX desenha. Lógica pura, sem Android.
package io.github.lhpalma.flashcards.core

/** Um trecho do texto: comum ou fórmula (`\( … \)` no meio da linha, `\[ … \]` em destaque, como no Anki). */
sealed interface MathPart {
    val range: IntRange

    data class Plain(override val range: IntRange) : MathPart
    data class Formula(override val range: IntRange, val display: Boolean) : MathPart
}

/** O texto tem alguma fórmula completa (com abertura e fechamento)? */
fun hasMath(text: String): Boolean = mathParts(text).any { it is MathPart.Formula }

/**
 * O texto em trechos comuns e fórmulas. O [MathPart.Formula.range] cobre só o conteúdo, sem os delimitadores.
 * Uma abertura sem fechamento fica como texto comum.
 */
fun mathParts(text: String): List<MathPart> {
    val out = mutableListOf<MathPart>()
    var plainStart = 0
    var i = 0
    while (i < text.length - 1) {
        if (text[i] == '\\' && (text[i + 1] == '(' || text[i + 1] == '[')) {
            val display = text[i + 1] == '['
            val close = text.indexOf(if (display) "\\]" else "\\)", i + 2)
            if (close >= 0) {
                if (i > plainStart) out.add(MathPart.Plain(plainStart until i))
                out.add(MathPart.Formula(i + 2 until close, display))
                i = close + 2
                plainStart = i
                continue
            }
        }
        // "\\(" é uma barra escrita, não uma fórmula: pula as duas barras juntas.
        i += if (text[i] == '\\' && text[i + 1] == '\\') 2 else 1
    }
    if (plainStart < text.length) out.add(MathPart.Plain(plainStart until text.length))
    return out
}

/** Classe que destaca um trecho de dentro da fórmula (a lacuna). É o único comando de HTML que o KaTeX aceita. */
const val MATH_MARK_CLASS = "mk"

/** Cores e letra do texto em volta das fórmulas, em CSS. */
data class MathStyle(
    val color: String,
    val markBg: String,
    val markFg: String,
    val sizePx: Float,
    val lineHeight: Float,
    val font: String, // nome da fonte do app, carregada da pasta katex/fonts
)

/**
 * A página que mostra o texto com as fórmulas desenhadas. [parts] é o texto em trechos com destaque (o formato de
 * [clozeRender]); com [maskIsText], o trecho destacado é a dica da lacuna escondida e fica como texto mesmo dentro
 * de uma fórmula. Todo o texto da ficha entra escapado: nada dele vira HTML ou script. O desenho em si fica no
 * render.js (a página não tem script embutido, e a política de segurança proíbe).
 */
fun mathHtml(parts: List<Pair<String, Boolean>>, style: MathStyle, maskIsText: Boolean = false): String {
    val full = StringBuilder()
    val marked = ArrayList<Boolean>()
    for ((t, mark) in parts) {
        full.append(t)
        repeat(t.length) { marked.add(mark) }
    }
    val text = full.toString()
    val body = StringBuilder()
    var inlineAt = -1 // onde começa no body a última fórmula no meio da linha, se o trecho anterior foi ela
    for (p in mathParts(text)) {
        when (p) {
            is MathPart.Plain -> {
                var range = p.range
                // Pontuação logo depois de uma fórmula fica na mesma linha que ela (sem vírgula sozinha no começo
                // da linha seguinte): fórmula e pontuação vão juntas num trecho que não quebra.
                val glued = text.substring(range).takeWhile { it in GLUED_PUNCTUATION }.length
                if (inlineAt >= 0 && glued > 0 && (range.first until range.first + glued).none { marked[it] }) {
                    body.insert(inlineAt, "<span class=\"nb\">")
                    body.append(escapeHtml(text.substring(range.first, range.first + glued))).append("</span>")
                    range = range.first + glued..range.last
                }
                inlineAt = -1
                runs(range, marked) { r, mark ->
                    val s = escapeHtml(text.substring(r)).replace("\n", "<br>")
                    body.append(if (mark) "<mark>$s</mark>" else s)
                }
            }
            is MathPart.Formula -> {
                val tex = StringBuilder()
                runs(p.range, marked) { r, mark ->
                    val s = text.substring(r)
                    tex.append(if (!mark) s else "\\htmlClass{$MATH_MARK_CLASS}{${if (maskIsText) "\\text{${escapeTexText(s)}}" else s}}")
                }
                val tag = if (p.display) "div" else "span"
                inlineAt = if (p.display) -1 else body.length
                body.append("<$tag class=\"tex\" data-display=\"${p.display}\">${escapeHtml(tex.toString())}</$tag>")
            }
        }
    }
    return """
        <!doctype html><html><head><meta charset="utf-8">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src file:; style-src file: 'unsafe-inline'; font-src file:">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <link rel="stylesheet" href="katex.min.css">
        <style>
        @font-face { font-family: '${style.font}'; src: url(fonts/${style.font}.ttf); }
        html, body { margin: 0; padding: 0; background: transparent; }
        body { color: ${style.color}; font: ${style.sizePx}px/${style.lineHeight} '${style.font}', monospace; overflow-wrap: anywhere; }
        mark, .$MATH_MARK_CLASS { background: ${style.markBg}; color: ${style.markFg}; }
        .katex { font-size: 0.82em; }
        span.tex { display: inline-block; } /* a linha cresce para caber frações e índices */
        .nb { white-space: nowrap; } /* fórmula e a pontuação logo depois dela */
        .$MATH_MARK_CLASS { display: inline-block; padding: 0.08em 0.12em; }
        .katex-display { margin: 0.3em 0; overflow-x: auto; overflow-y: hidden; }
        </style></head>
        <body><div id="c">$body</div>
        <script src="katex.min.js"></script><script src="mhchem.min.js"></script><script src="render.js"></script>
        </body></html>
    """.trimIndent()
}

/** Pontuação que fica grudada na fórmula antes dela, sem quebra de linha entre as duas. */
private const val GLUED_PUNCTUATION = ",.;:!?)]}…"

/** Percorre [range] em blocos com o mesmo destaque. */
private inline fun runs(range: IntRange, marked: List<Boolean>, f: (IntRange, Boolean) -> Unit) {
    var start = range.first
    while (start <= range.last) {
        var end = start
        while (end + 1 <= range.last && marked[end + 1] == marked[start]) end++
        f(start..end, marked[start])
        start = end + 1
    }
}

fun escapeHtml(s: String): String = buildString(s.length) {
    for (c in s) when (c) {
        '&' -> append("&amp;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '"' -> append("&quot;")
        '\'' -> append("&#39;")
        else -> append(c)
    }
}

/** Escapa texto comum para dentro de `\text{…}`. */
private fun escapeTexText(s: String): String = buildString {
    for (c in s) when (c) {
        '\\' -> append("\\textbackslash{}")
        '{', '}', '$', '&', '#', '%', '_' -> append('\\').append(c)
        '^' -> append("\\textasciicircum{}")
        '~' -> append("\\textasciitilde{}")
        else -> append(c)
    }
}

/**
 * O começo do texto, com até uns [max] caracteres e "…" no fim se cortou, para a prévia na lista de fichas. Nunca
 * corta uma fórmula ao meio (ela entra inteira ou fica de fora), para o KaTeX ainda conseguir desenhar.
 */
fun mathPreview(text: String, max: Int): String {
    val t = text.replace(Regex("\\s+"), " ").trim()
    if (t.length <= max) return t
    val out = StringBuilder()
    for (p in mathParts(t)) {
        val left = max - out.length
        if (left <= 0) break
        val raw = when (p) {
            is MathPart.Plain -> t.substring(p.range)
            is MathPart.Formula -> t.substring(p.range.first - 2, p.range.last + 3)
        }
        if (raw.length <= left) out.append(raw)
        else {
            // Uma fórmula que não cabe fica de fora; texto comum é cortado no último espaço que cabe.
            if (p is MathPart.Plain) out.append(raw.take(left).substringBeforeLast(' ', raw.take(left)))
            break
        }
    }
    return out.toString().trimEnd() + "…"
}
