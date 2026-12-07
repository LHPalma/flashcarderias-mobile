// Página que desenha um diagrama da ficha numa WebView (assets/diagram). Lógica pura, sem Android.
package io.github.lhpalma.flashcards.core

/**
 * Aparência do diagrama: [color] em CSS (linhas e textos), [font] é uma das fontes do app (em assets/katex/fonts),
 * [maxHeightPx] é a altura máxima na ficha (0: sem limite) e, com [fit], o diagrama ocupa a tela toda (tela cheia).
 */
data class DiagramStyle(
    val color: String,
    val font: String = "share_tech_mono",
    val sizePx: Float = 16f,
    val maxHeightPx: Int = 0,
    val fit: Boolean = false,
)

/** Arquivos da página, relativos à pasta assets/diagram do app. */
fun diagramScripts(kind: DiagramKind): List<String> = when (kind) {
    DiagramKind.DOT -> listOf("viz-global.js", "diagram.js")
    DiagramKind.MERMAID -> listOf("mermaid.min.js", "diagram.js")
    DiagramKind.SVG -> listOf("diagram.js")
}

/**
 * HTML que desenha o diagrama. O código entra escapado num `<pre>` escondido, e a página só roda os scripts do app:
 * nada da rede, nada do texto da ficha vira HTML. O Graphviz é WebAssembly, daí o `'wasm-unsafe-eval'`; o Mermaid
 * põe estilos no SVG, daí o `'unsafe-inline'` dos estilos.
 */
fun diagramHtml(kind: DiagramKind, source: String, style: DiagramStyle): String {
    val scripts = diagramScripts(kind).joinToString("") { "<script src=\"$it\"></script>" }
    return """
        <!doctype html><html><head><meta charset="utf-8">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src file: 'wasm-unsafe-eval'; style-src 'unsafe-inline'; img-src data:; font-src file:">
        <meta name="viewport" content="width=device-width, initial-scale=1${if (style.fit) "" else ", user-scalable=no"}">
        <style>
        @font-face { font-family: '${style.font}'; src: url(../katex/fonts/${style.font}.ttf); }
        html, body { margin: 0; padding: 0; background: transparent; }
        body { color: ${style.color}; font: ${style.sizePx}px '${style.font}', monospace; }
        #c { display: flex; justify-content: center; align-items: center; ${if (style.fit) "min-height: 100vh;" else ""} }
        #c > svg, #c > img { display: block; max-width: 100%; }
        svg text { font-family: '${style.font}', monospace; }
        #c.err { display: block; }
        .msg { opacity: 0.85; font-size: 0.8em; margin-bottom: 4px; }
        pre { margin: 0; font: inherit; font-size: 0.8em; white-space: pre-wrap; overflow-wrap: anywhere; opacity: 0.7; }
        </style></head>
        <body data-kind="${kind.tag}" data-color="${escapeHtml(style.color)}" data-max-height="${style.maxHeightPx}" data-fit="${style.fit}">
        <div id="c"></div><pre id="src" hidden>${escapeHtml(source)}</pre>
        $scripts
        </body></html>
    """.trimIndent()
}

/** Modelos para começar um diagrama no editor: nome e código. */
fun diagramTemplates(kind: DiagramKind): List<Pair<String, String>> = when (kind) {
    DiagramKind.DOT -> listOf(
        "Grafo" to """
            graph {
              layout=circo
              node [shape=circle]
              a -- b -- c -- a
              c -- d
            }
        """.trimIndent(),
        "Dirigido" to """
            digraph {
              node [shape=circle]
              a -> b -> c -> a
              a -> c [label="5"]
            }
        """.trimIndent(),
        "Árvore" to """
            digraph {
              node [shape=circle]
              r -> a
              r -> b
              a -> c
              a -> d
              b -> e
            }
        """.trimIndent(),
        "Autômato" to """
            digraph {
              rankdir=LR
              node [shape=circle]
              inicio [shape=point]
              q2 [shape=doublecircle]
              inicio -> q0
              q0 -> q1 [label="a"]
              q1 -> q1 [label="b"]
              q1 -> q2 [label="a"]
            }
        """.trimIndent(),
        "Fluxo" to """
            digraph {
              node [shape=box]
              teste [label="n > 1?", shape=diamond]
              inicio -> teste
              teste -> "n = n / 2" [label="sim"]
              "n = n / 2" -> teste
              teste -> fim [label="não"]
            }
        """.trimIndent(),
    )
    DiagramKind.MERMAID -> listOf(
        "Fluxo" to """
            flowchart TD
              A[Problema] --> B{Tem solução conhecida?}
              B -->|sim| C[Aplicar]
              B -->|não| D[Dividir em partes]
              D --> A
        """.trimIndent(),
        "Sequência" to """
            sequenceDiagram
              Cliente->>Servidor: SYN
              Servidor->>Cliente: SYN-ACK
              Cliente->>Servidor: ACK
        """.trimIndent(),
        "Estados" to """
            stateDiagram-v2
              [*] --> Pronto
              Pronto --> Executando: escalonado
              Executando --> Pronto: interrupção
              Executando --> Bloqueado: espera E/S
              Bloqueado --> Pronto: E/S concluída
              Executando --> [*]
        """.trimIndent(),
        "Classes" to """
            classDiagram
              Animal <|-- Cachorro
              Animal <|-- Gato
              Animal : +String nome
              Animal : +comer()
              Cachorro : +latir()
        """.trimIndent(),
        "Mapa mental" to """
            mindmap
              root((Grafos))
                Caminhos
                  Euleriano
                  Hamiltoniano
                Árvores
                Coloração
        """.trimIndent(),
        "Pizza" to """
            pie title Composição do ar
              "Nitrogênio" : 78
              "Oxigênio" : 21
              "Outros" : 1
        """.trimIndent(),
    )
    DiagramKind.SVG -> listOf(
        "Formas" to """
            <svg viewBox="0 0 200 100" width="200" height="100">
              <circle cx="50" cy="50" r="30" fill="none" stroke="currentColor" stroke-width="3"/>
              <line x1="80" y1="50" x2="120" y2="50" stroke="currentColor" stroke-width="3"/>
              <rect x="120" y="20" width="60" height="60" fill="none" stroke="currentColor" stroke-width="3"/>
            </svg>
        """.trimIndent(),
    )
}
