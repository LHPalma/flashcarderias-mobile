package io.github.lhpalma.flashcards.core

import io.github.lhpalma.flashcards.core.DiffKind.EXTRA
import io.github.lhpalma.flashcards.core.DiffKind.MISSING
import io.github.lhpalma.flashcards.core.DiffKind.SAME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerTest {
    @Test fun `ignora maiusculas, acentos e espacos extras`() {
        val r = compareAnswer("  o   PAO ", "O pão")
        assertTrue(r.correct)
        assertEquals(listOf(DiffPart("O pão", SAME)), r.parts) // mostra a grafia da resposta
    }

    @Test fun `marca o que sobrou e o que faltou`() {
        val r = compareAnswer("a pãos", "o pão")
        assertFalse(r.correct)
        assertEquals(
            listOf(DiffPart("a", EXTRA), DiffPart("o", MISSING), DiffPart(" pão", SAME), DiffPart("s", EXTRA)),
            r.parts,
        )
    }

    @Test fun `resposta vazia mostra tudo como faltando`() {
        assertEquals(listOf(DiffPart("Fêmur", MISSING)), compareAnswer("", "Fêmur").parts)
    }

    @Test fun `juntando os trechos iguais e os que faltaram sai a resposta certa`() {
        val expected = "Bíceps braquial"
        val r = compareAnswer("biseps braqueal", expected)
        assertEquals(expected, r.parts.filter { it.kind != EXTRA }.joinToString("") { it.text })
        assertEquals("biseps braqueal", r.parts.filter { it.kind != MISSING }.joinToString("") { it.text }.lowercase().let { foldAll(it) })
    }

    @Test fun `textos muito longos so comparam se sao iguais`() {
        val long = "a".repeat(500)
        assertTrue(compareAnswer(long, long.uppercase()).correct)
        assertFalse(compareAnswer(long, long + "b").correct)
    }

    private fun foldAll(s: String) = s.map(::foldChar).joinToString("")
}
