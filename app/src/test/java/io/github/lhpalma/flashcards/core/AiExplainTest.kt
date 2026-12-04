package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiExplainTest {
    @Test fun `o pedido traz a ficha com deck e tags`() {
        val r = explainRequest("  Quantas arestas tem \\(K_n\\)? ", "\\(\\binom{n}{2}\\)", "Teoria dos Grafos", listOf("grafos", "contagem"))
        assertTrue(r.contains("Deck: Teoria dos Grafos\nTags: grafos contagem\nPergunta: Quantas arestas tem \\(K_n\\)?\nResposta: \\(\\binom{n}{2}\\)\n"))
        assertTrue(r.endsWith("Explique essa resposta para quem não sabia."))
        assertFalse(explainRequest("a", "b", null, emptyList()).contains("Deck:"))
    }

    @Test fun `limpa markdown que escapou`() {
        assertEquals("Grau é o número de vizinhos.\n\nExemplo: no triângulo, 2.", cleanExplanation("## Ideia\n**Grau** é o número de vizinhos.\n\n\n\nExemplo: no triângulo, 2.  ").replace("Ideia\n", ""))
    }

    @Test fun `corta textos longos numa frase inteira`() {
        val long = "Uma frase curta. ".repeat(200)
        val out = cleanExplanation(long)
        assertTrue(out.length <= AI_EXPLAIN_MAX_CHARS)
        assertTrue(out.endsWith("."))
        val noStop = "a".repeat(AI_EXPLAIN_MAX_CHARS + 50)
        assertTrue(cleanExplanation(noStop).endsWith("…"))
    }
}
