package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProofTest {
    private fun ok(source: String) = (parseProof(source) as ProofParse.Ok).proof
    private fun error(source: String) = (parseProof(source) as ProofParse.Error).message

    @Test fun `le enunciado, passagens, alternativas e o porque`() {
        val p = ok(
            """
            Mostre que Var(aX+b) = a² Var(X)

            # Quanto vale E(aX+b)?
            + aμ + b
            - a²μ + b
            - aμ
            ? A constante sai sem quadrado.
            #
            + a(X − μ)
            - X − μ
            """.trimIndent(),
        )
        assertEquals("Mostre que Var(aX+b) = a² Var(X)", p.statement)
        assertEquals(ProofStep("Quanto vale E(aX+b)?", "aμ + b", listOf("a²μ + b", "aμ"), "A constante sai sem quadrado."), p.steps[0])
        assertEquals(ProofStep("", "a(X − μ)", listOf("X − μ")), p.steps[1])
    }

    @Test fun `linhas sem marcador continuam o item anterior, e dentro de formula em destaque o menos nao e marcador`() {
        val p = ok("Prove\n\\[\n- x = 0\n\\]\n# Próxima\n+ \\[\na\n- b\n\\]\n- outra\nem duas linhas")
        assertEquals("Prove\n\\[\n- x = 0\n\\]", p.statement)
        assertEquals("\\[\na\n- b\n\\]", p.steps[0].answer)
        assertEquals(listOf("outra\nem duas linhas"), p.steps[0].wrong)
    }

    @Test fun `um menos colado no texto nao e alternativa`() {
        val p = ok("Prove\n# p\n+ certa\n-2μ² + μ²\n- errada")
        assertEquals("certa\n-2μ² + μ²", p.steps[0].answer)
    }

    @Test fun `explica o que falta`() {
        assertTrue(error("# p\n+ a\n- b").startsWith("Comece pelo enunciado"))
        assertTrue(error("Só o enunciado").startsWith("Falta a primeira passagem"))
        assertTrue(error("E\n# p\n- b").contains("exatamente uma linha certa"))
        assertTrue(error("E\n# p\n+ a\n+ c\n- b").contains("exatamente uma linha certa"))
        assertTrue(error("E\n# p\n+ a").contains("alternativa errada"))
        assertTrue(error("E\n# p\n+ a\n- a").contains("repetidas"))
        assertTrue(error("E\n# p\n+ a\n- b\n# q\n+ a").startsWith("Passagem 2"))
    }

    @Test fun `as alternativas sao as mesmas e a ordem so muda com a semente`() {
        val step = ProofStep("", "certa", listOf("x", "y", "z"))
        assertEquals(proofOptions(step, 7), proofOptions(step, 7))
        assertEquals(setOf("certa", "x", "y", "z"), proofOptions(step, 7).toSet())
        assertTrue((1L..30L).map { proofOptions(step, it) }.toSet().size > 1)
    }

    @Test fun `passagens erradas vao e voltam do texto`() {
        assertEquals("0,2", formatMissed(setOf(2, 0)))
        assertEquals(setOf(0, 2), parseMissed("0,2"))
        assertEquals(emptySet<Int>(), parseMissed(""))
    }

    @Test fun `o intervalo da revisao depende dos erros`() {
        assertEquals(3, nextProofInterval(0, total = 6, missed = 0))
        assertEquals(25, nextProofInterval(10, total = 6, missed = 0))
        assertEquals(1, nextProofInterval(0, total = 6, missed = 2))
        assertEquals(12, nextProofInterval(10, total = 6, missed = 2))
        assertEquals(2, nextProofInterval(1, total = 2, missed = 1))
        assertEquals(1, nextProofInterval(10, total = 6, missed = 3))
        assertEquals(365, nextProofInterval(300, total = 6, missed = 0))
    }
}
