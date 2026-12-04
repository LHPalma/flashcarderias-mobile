package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShuffleTest {
    private val ids = (1L..50L).toList()

    @Test fun `embaralha sem perder nem repetir fichas`() {
        val out = dailyShuffle(ids, 20_000) { it }
        assertEquals(ids.toSet(), out.toSet())
        assertEquals(ids.size, out.size)
        assertNotEquals(ids, out)
    }

    @Test fun `mesmo dia mesma ordem, outro dia outra ordem`() {
        val today = dailyShuffle(ids, 20_000) { it }
        assertEquals(today, dailyShuffle(ids.reversed(), 20_000) { it }) // não depende da ordem de entrada
        assertNotEquals(today, dailyShuffle(ids, 20_001) { it })
        // A primeira ficha não é sempre a mesma ao longo dos dias.
        assertTrue((20_000L until 20_030L).map { dailyShuffle(ids, it) { id -> id }.first() }.toSet().size > 10)
    }

    @Test fun `progresso do treino so vale no mesmo dia`() {
        val raw = formatPracticeDone(20_000, setOf(5, 1, 3))
        assertEquals("20000:1,3,5", raw)
        assertEquals(setOf(1L, 3L, 5L), parsePracticeDone(raw, 20_000))
        assertEquals(emptySet<Long>(), parsePracticeDone(raw, 20_001))
        assertEquals(emptySet<Long>(), parsePracticeDone(null, 20_000))
        assertEquals(emptySet<Long>(), parsePracticeDone("lixo", 20_000))
        assertEquals(emptySet<Long>(), parsePracticeDone("20000:", 20_000))
    }
}
