package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesTest {
    private val text = "O Sistema 1 é {{c1::rápido}} e {{c2::intuitivo::como?}}."

    @Test fun `atalhos ganham numeros depois do maior ja usado`() {
        assertEquals("{{c1::a}} {{c2::b}} {{c3::c::dica}}", normalizeCloze("{{a}} {{b}} {{c::dica}}"))
        assertEquals("{{c2::a}} {{c3::b}} {{c1::x}}", normalizeCloze("{{a}} {{b}} {{c1::x}}"))
        assertTrue(hasCloze("{{a}}"))
        assertFalse(hasCloze("sem lacuna { nem } isso"))
    }

    @Test fun `le trechos, numeros e dicas`() {
        assertEquals(
            listOf(
                ClozePart.Plain("O Sistema 1 é "), ClozePart.Hole(1, "rápido", null),
                ClozePart.Plain(" e "), ClozePart.Hole(2, "intuitivo", "como?"), ClozePart.Plain("."),
            ),
            parseCloze(text),
        )
        assertEquals(listOf(1, 2), clozeNumbers(text))
        assertEquals(listOf(1), clozeNumbers("{{c1::a}} e {{c1::b}}")) // mesmo número = uma ficha
    }

    @Test fun `frente esconde so a lacuna da ficha, verso revela`() {
        assertEquals(listOf("O Sistema 1 é " to false, "[...]" to true, " e intuitivo." to false), clozeRender(text, 1, reveal = false))
        assertEquals(listOf("O Sistema 1 é rápido e " to false, "[como?]" to true, "." to false), clozeRender(text, 2, reveal = false))
        assertEquals(listOf("O Sistema 1 é " to false, "rápido" to true, " e intuitivo." to false), clozeRender(text, 1, reveal = true))
        assertEquals("a / b", clozeAnswer("{{c1::a}} e {{c1::b}}", 1))
    }

    @Test fun `nota de lacunas gera uma ficha por lacuna, em texto simples`() {
        val faces = noteFaces(NoteType.CLOZE, text, "Kahneman, cap. 1", reverse = false)
        assertEquals(listOf(1, 2), faces.map { it.ord })
        assertEquals("O Sistema 1 é [...] e intuitivo.", faces[0].front)
        assertEquals("O Sistema 1 é [rápido] e intuitivo.\n\nKahneman, cap. 1", faces[0].back)
        assertEquals("O Sistema 1 é rápido e [como?].", faces[1].front)
    }

    @Test fun `nota basica gera a invertida so quando pedida`() {
        assertEquals(listOf(NoteFace(0, "dog", "cão")), noteFaces(NoteType.BASIC, "dog", "cão", reverse = false))
        assertEquals(
            listOf(NoteFace(0, "dog", "cão"), NoteFace(1, "cão", "dog")),
            noteFaces(NoteType.BASIC, "dog", "cão", reverse = true),
        )
    }

    @Test fun `esconder a selecao cria a proxima lacuna`() {
        assertEquals("O {{c1::Sol}} nasce" to 13, wrapCloze("O Sol nasce", 2, 5))
        assertEquals("{{c1::a}} e {{c2::b}}" to 21, wrapCloze("{{c1::a}} e b", 12, 13))
        assertEquals("x {{c1::}}" to 8, wrapCloze("x ", 2, 2)) // sem seleção: lacuna vazia, cursor dentro
    }
}
