package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MathTest {
    private val style = MathStyle("rgba(0, 0, 0, 1.0)", "black", "white", 20f, 1.1f, "vt323")

    private fun body(html: String) = html.substringAfter("<div id=\"c\">").substringBefore("</div>\n<script")

    @Test fun findsInlineAndDisplayFormulas() {
        val text = """Arestas: \(\frac{n(n-1)}{2}\) e \[\sum_{v} d(v) = 2m\]"""
        val parts = mathParts(text)
        assertEquals(listOf("Arestas: ", "\\frac{n(n-1)}{2}", " e ", "\\sum_{v} d(v) = 2m"), parts.map { text.substring(it.range) })
        assertEquals(listOf(false, true, false, true), parts.map { it is MathPart.Formula })
        assertTrue((parts[3] as MathPart.Formula).display)
        assertFalse((parts[1] as MathPart.Formula).display)
    }

    @Test fun unclosedOrEscapedDelimitersAreText() {
        assertFalse(hasMath("""abre \( e não fecha"""))
        assertFalse(hasMath("""barra dupla \\(x\\) não é fórmula"""))
        assertFalse(hasMath("δ(G) e Δ(G), sem LaTeX"))
        assertTrue(hasMath("""\(x\)"""))
    }

    @Test fun textIsEscapedAndCannotBecomeHtml() {
        val html = body(mathHtml(listOf("""<img src=x onerror=alert(1)> \(a<b\) & "c"""" to false), style))
        assertFalse(html.contains("<img"))
        assertTrue(html.contains("&lt;img src=x onerror=alert(1)&gt; "))
        assertTrue(html.contains("""<span class="tex" data-display="false">a&lt;b</span>"""))
        assertTrue(html.contains("&amp; &quot;c&quot;"))
    }

    @Test fun pageHasNoInlineScriptAndLocksDownLoading() {
        val html = mathHtml(listOf("""\(x\)""" to false), style)
        assertTrue(html.contains("default-src 'none'; script-src file:;"))
        assertEquals(3, Regex("<script src=").findAll(html).count())
        assertFalse(Regex("<script>").containsMatchIn(html))
    }

    @Test fun clozeMarkInsideFormulaUsesHighlightClass() {
        val parts = clozeRender("""Arestas de \(K_n\): \({{c1::\frac{n(n-1)}{2}}}\)""", 1, reveal = true)
        val html = body(mathHtml(parts, style))
        assertTrue(html, html.contains("""data-display="false">\htmlClass{mk}{\frac{n(n-1)}{2}}</span>"""))
        assertTrue(html.contains("""data-display="false">K_n</span>"""))
    }

    @Test fun hiddenHoleInsideFormulaIsText() {
        val parts = clozeRender("""\(E = {{c1::mc^2::fórmula}}\)""", 1, reveal = false)
        val html = body(mathHtml(parts, style, maskIsText = true))
        assertTrue(html, html.contains("""E = \htmlClass{mk}{\text{[fórmula]}}"""))
    }

    @Test fun markOutsideFormulaUsesMarkTag() {
        val parts = clozeRender("""O {{c1::grau}} de \(v\)""", 1, reveal = true)
        val html = body(mathHtml(parts, style))
        assertTrue(html, html.startsWith("O <mark>grau</mark> de <span class=\"tex\""))
    }

    @Test fun newlinesBecomeBreaks() {
        assertTrue(body(mathHtml(listOf("a\nb \\(x\\)" to false), style)).startsWith("a<br>b "))
    }

    @Test fun previewKeepsShortTextAsIs() {
        assertEquals("a \\(x^2\\) b", mathPreview("a  \\(x^2\\)\n b", 50))
    }

    @Test fun previewNeverCutsAFormula() {
        val t = "o grau é \\(\\frac{1}{n}\\sum_v d(v) = \\frac{2m}{n}\\) e mais texto"
        assertEquals("o grau é…", mathPreview(t, 20))
        assertEquals("o grau é \\(\\frac{1}{n}\\sum_v d(v) = \\frac{2m}{n}\\) e mais…", mathPreview(t, 60))
    }

    @Test fun previewCutsPlainTextAtASpace() {
        assertEquals("um dois…", mathPreview("um dois três quatro", 10))
    }

    @Test fun punctuationAfterAFormulaStaysOnItsLine() {
        val b = body(mathHtml(listOf("como \\(a/b\\), depende" to false), style))
        assertTrue(b, b.startsWith("como <span class=\"nb\"><span class=\"tex\" data-display=\"false\">a/b</span>,</span> depende"))
    }

    @Test fun onlyPunctuationRightAfterTheFormulaIsGlued() {
        val b = body(mathHtml(listOf("\\(x\\) e, \\[y\\]. fim" to false), style))
        assertFalse(b, b.contains("e,</span>"))
        assertFalse(b, b.contains("nb\"><div"))
    }
}
