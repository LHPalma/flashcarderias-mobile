package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTest {
    @Test fun textWithoutImagesIsOneBlock() {
        val parts = listOf("só texto, com \\(x^2\\)" to false)
        assertEquals(listOf(Block.Text(parts)), blocks(parts))
        assertFalse(hasImage("![sem arquivo]()"))
    }

    @Test fun splitsTextAndImagesAndDropsTheLineBreaksAroundThem() {
        val text = "Quantas arestas?\n![grafo K4](abc123.png)\nConte com calma."
        assertEquals(
            listOf(
                Block.Text(listOf("Quantas arestas?" to false)),
                Block.Image("abc123.png", "grafo K4", marked = false),
                Block.Text(listOf("Conte com calma." to false)),
            ),
            blocks(listOf(text to false)),
        )
        assertEquals(listOf(Block.Image("a.jpg", "", false)), blocks(listOf("![](a.jpg)" to false)))
    }

    @Test fun imageInsideAHighlightIsMarked() {
        // A resposta de uma lacuna é uma imagem: ela sai destacada, e o texto mantém os seus destaques.
        val parts = listOf("O osso " to false, "maior" to true, " é:\n" to false, "![fêmur](f.jpg)" to true)
        assertEquals(
            listOf(
                Block.Text(listOf("O osso " to false, "maior" to true, " é:" to false)),
                Block.Image("f.jpg", "fêmur", marked = true),
            ),
            blocks(parts),
        )
    }

    @Test fun onlyPlainFileNamesCount() {
        for (bad in listOf("../segredo.jpg", "pasta/a.png", "/data/a.png", "a.exe", ".escondido.png", "http://x.com/a.png")) {
            assertFalse(bad, hasImage("![x]($bad)"))
            assertFalse(bad, isMediaName(bad))
        }
        assertTrue(isMediaName("3f9a_foto-1.JPEG"))
    }

    @Test fun refsLabelsAndStrip() {
        val text = "Veja ![mapa](m.webp) e ![](n.gif).\n\n\n![mapa](m.webp)"
        assertEquals(setOf("m.webp", "n.gif"), imageRefs(text))
        assertEquals("Veja [imagem: mapa] e [imagem].\n\n\n[imagem: mapa]", labelMedia(text))
        assertEquals("Veja  e .", stripMedia(text))
    }

    @Test fun markdownCleansTheDescription() {
        assertEquals("![grafo K4 em destaque](a.png)", imageMarkdown("a.png", "grafo [K4] em\ndestaque"))
        assertEquals(listOf(Block.Image("a.png", "grafo K4 em destaque", false)), blocks(listOf(imageMarkdown("a.png", "grafo [K4] em\ndestaque") to false)))
    }

    @Test fun ankiImgTagsBecomeImages() {
        assertEquals("Que osso?\n![fêmur & cia](femur.jpg)", htmlToText("""Que osso?<br><img src="femur.jpg" alt="fêmur &amp; cia">"""))
        assertEquals("[imagem]", htmlToText("<img src='pasta/a.png'>")) // com pasta não dá para achar no app
        assertEquals("![](a.png)", htmlToText("<img alt='' src=a.png />"))
    }

    @Test fun exportAndImportKeepTheImages() {
        val cards = listOf(ParsedCard("Quantas arestas?\n![grafo \"K4\"](k4.png)", "6", listOf("grafos"), "![](dica.png)"))
        val txt = toAnki("Grafos", cards)
        assertTrue(txt, txt.contains("""<img src="k4.png" alt="grafo &quot;K4&quot;">"""))
        assertEquals(cards, parseAnki(txt).cards)
    }

    @Test fun renamesTheFilesCitedInTheText() {
        val names = mapOf("foto 1.jpg" to "abc.jpg", "b.png" to "def.png")
        assertEquals(
            """<img src="abc.jpg"> e ![x](def.png) e <img src="outra.png">""",
            renameMediaRefs("""<img src='foto 1.jpg'> e ![x](b.png) e <img src="outra.png">""", names),
        )
        assertEquals(listOf(ParsedCard("Veja![](abc.jpg)", "ok", emptyList())), parseAnki(renameMediaRefs("#html:true\nVeja<img src=\"foto 1.jpg\">\tok", names)).cards)
    }

    private val dot = "```dot\ngraph { a -- b }\n```"

    @Test fun diagramBlocksSplitTheText() {
        val text = "Quantos vértices?\n$dot\nE agora ![k4](k.png)"
        assertEquals(
            listOf(
                Block.Text(listOf("Quantos vértices?" to false)),
                Block.Diagram(DiagramKind.DOT, "graph { a -- b }", marked = false),
                Block.Text(listOf("E agora " to false)),
                Block.Image("k.png", "k4", marked = false),
            ),
            blocks(listOf(text to false)),
        )
        // graphviz é sinônimo de dot; maiúsculas valem; o código pode ter várias linhas e uma imagem no meio não conta.
        val multi = "```Graphviz\ndigraph {\n  a -> b [label=\"![x](a.png)\"]\n}\n```"
        assertEquals(listOf(Block.Diagram(DiagramKind.DOT, "digraph {\n  a -> b [label=\"![x](a.png)\"]\n}", false)), blocks(listOf(multi to false)))
        assertEquals(listOf(Block.Diagram(DiagramKind.SVG, "<svg/>", true)), blocks(listOf("```svg\n<svg/>\n```" to true)))
        val mm = "```mermaid\nflowchart TD\n  A[Início] -->|sim| B\n```"
        assertEquals(listOf(Block.Diagram(DiagramKind.MERMAID, "flowchart TD\n  A[Início] -->|sim| B", false)), blocks(listOf(mm to false)))
    }

    @Test fun unknownOrUnclosedFencesStayText() {
        for (t in listOf("```python\nprint(1)\n```", "```dot\ngraph {}", "``` dot graph {} ```")) {
            assertFalse(t, hasDiagram(t))
            assertEquals(listOf(Block.Text(listOf(t to false))), blocks(listOf(t to false)))
        }
    }

    @Test fun diagramsGetLabelsAndAreStripped() {
        val text = "Veja:\n$dot\n![](a.png)"
        assertEquals("Veja:\n[diagrama]\n[imagem]", labelMedia(text))
        assertEquals("Veja:\n$dot\n[imagem]", labelMedia(text, keepDiagrams = true))
        assertEquals("Veja:", stripMedia(text))
        assertTrue(hasMedia(text))
        assertEquals("```dot\na -- b\n```", diagramMarkdown(DiagramKind.DOT, "\na -- b\n\n"))
    }

    @Test fun diagramsSurviveTheAnkiFile() {
        val svg = "```svg\n<svg viewBox=\"0 0 10 10\"><circle r=\"4\" cx=\"5\" cy=\"5\"/></svg>\n```"
        val cards = listOf(ParsedCard("Quantas arestas?\n```dot\ndigraph { a -> b; b -> c }\n```", svg, emptyList()))
        val txt = toAnki("Grafos", cards)
        assertTrue(txt, txt.contains("digraph { a -&gt; b; b -&gt; c }<br>```"))
        assertEquals(cards, parseAnki(txt).cards)
    }

    @Test fun diagramPageEscapesTheCode() {
        val html = diagramHtml(DiagramKind.DOT, "graph { a [label=\"</pre><script>x()</script>\"] }", DiagramStyle("rgba(0, 0, 0, 1.0)"))
        assertFalse(html.contains("<script>x()"))
        assertTrue(html.contains("&lt;/pre&gt;&lt;script&gt;"))
        assertTrue(html.contains("<script src=\"viz-global.js\"></script><script src=\"diagram.js\"></script>"))
        assertTrue(html.contains("data-kind=\"dot\""))
        assertFalse(diagramHtml(DiagramKind.SVG, "<svg/>", DiagramStyle("red")).contains("viz-global.js"))
        assertTrue(diagramHtml(DiagramKind.MERMAID, "pie", DiagramStyle("red")).contains("<script src=\"mermaid.min.js\"></script><script src=\"diagram.js\"></script>"))
    }

    @Test fun everyTemplateIsADiagram() {
        for (k in DiagramKind.entries) for ((name, code) in diagramTemplates(k)) {
            assertEquals(name, listOf(Block.Diagram(k, code, false)), blocks(listOf(diagramMarkdown(k, code) to false)))
        }
    }
}
