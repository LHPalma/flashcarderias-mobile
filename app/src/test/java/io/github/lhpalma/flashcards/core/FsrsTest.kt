package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FsrsTest {
    /**
     * Mesmo caso do teste `test_memo_state` da implementação de referência (py-fsrs): Errei, e depois Bom 5 vezes,
     * nos dias 0, 0, 1, 4, 12 e 33. A memória final tem de bater com a de lá.
     */
    @Test fun `memoria bate com a implementacao de referencia`() {
        var m: Memory? = null
        val steps = listOf(1 to null, 3 to 0, 3 to 1, 3 to 3, 3 to 8, 3 to 21)
        for ((g, elapsed) in steps) m = Fsrs.next(m, g, elapsed)
        assertEquals(53.62691, m!!.stability, 1e-4)
        assertEquals(6.3574867, m.difficulty, 1e-4)
    }

    @Test fun `varios Faceis seguidos levam a dificuldade ao minimo`() {
        // Caso `test_repeated_correct_reviews` da referência: 10 Fáceis no mesmo dia.
        var m: Memory? = null
        repeat(10) { m = Fsrs.next(m, 4, if (m == null) null else 0) }
        assertEquals(1.0, m!!.difficulty, 0.0)
    }

    @Test fun `com meta de 90 porcento o intervalo e a propria estabilidade, e meta menor espaca mais`() {
        assertEquals(54, Fsrs.interval(53.62691, 0.9))
        assertTrue(Fsrs.interval(53.62691, 0.8) > 54)
        assertTrue(Fsrs.interval(53.62691, 0.95) < 54)
        assertEquals(0.9, Fsrs.retrievability(10.0, 10.0), 1e-9) // na estabilidade, 90% de chance
    }

    @Test fun `agendar com FSRS mantem os passos em minutos e da dias ao graduar`() {
        val c = newSrs(NOW)
        val again = scheduleFsrs(c, 1, NOW, LearningMode.FAST, 0.9)
        assertEquals(CardState.LEARNING, again.state)
        assertEquals(NOW + MIN, again.due)
        assertTrue(again.stability > 0)
        val good = scheduleFsrs(c, 3, NOW, LearningMode.FAST, 0.9)
        assertEquals(CardState.REVIEW, good.state)
        assertEquals(Fsrs.interval(Fsrs.initialStability(3), 0.9), good.interval)
        assertEquals(NOW, good.lastReview)
    }

    @Test fun `em revisao, Dificil menor que Bom menor que Facil`() {
        val c = Srs(CardState.REVIEW, 2.5, 10, 3, 0, NOW, stability = 10.0, difficulty = 5.0, lastReview = NOW - 10 * DAY_MS)
        val days = listOf(2, 3, 4).map { scheduleFsrs(c, it, NOW, LearningMode.FAST, 0.9).interval }
        assertTrue(days[0] < days[1] && days[1] < days[2])
        val lapse = scheduleFsrs(c, 1, NOW, LearningMode.FAST, 0.9)
        assertEquals(CardState.LEARNING, lapse.state)
        assertTrue(lapse.stability < 10.0)
    }

    @Test fun `ficha antiga sem memoria usa o intervalo como estabilidade`() {
        val old = Srs(CardState.REVIEW, 2.5, 20, 3, 0, NOW)
        assertEquals(Memory(20.0, 5.0), memoryFromClassic(old))
        assertNotNull(scheduleFsrs(old, 3, NOW, LearningMode.FAST, 0.9).stability)
        assertNull(recallChance(newSrs(NOW), NOW))
    }

    @Test fun `repassar o historico reconstroi a memoria`() {
        val day = DAY_MS
        val c = replayFsrs(listOf(NOW to 3, NOW + day to 3, NOW + 4 * day to 3), LearningMode.FAST, 0.9)!!
        assertEquals(CardState.REVIEW, c.state)
        assertEquals(NOW + 4 * day, c.lastReview)
        assertTrue(c.stability > Fsrs.initialStability(3))
        assertNull(replayFsrs(emptyList(), LearningMode.FAST, 0.9))
    }
}
