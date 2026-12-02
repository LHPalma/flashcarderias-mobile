package io.github.lhpalma.flashcards.core

import io.github.lhpalma.flashcards.core.CardState.LEARNING
import io.github.lhpalma.flashcards.core.CardState.REVIEW
import io.github.lhpalma.flashcards.core.LearningMode.STRICT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

val NOW: Long = LocalDateTime.of(2026, 6, 10, 15, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

private fun review(interval: Int = 10, ease: Double = 2.5, state: CardState = REVIEW, due: Long = startOfDay(NOW)) =
    Srs(state, ease, interval, reps = 3, lapses = 0, due = due)

class NewCardTest {
    @Test fun `Errei mantem em aprendizado por 1 min`() {
        val r = schedule(newSrs(NOW), 1, NOW)
        assertEquals(LEARNING, r.state)
        assertEquals(NOW + MIN, r.due)
    }

    @Test fun `Bom gradua para 1 dia, Facil para 4 dias`() {
        val good = schedule(newSrs(NOW), 3, NOW)
        assertEquals(REVIEW, good.state)
        assertEquals(1, good.interval)
        assertEquals(1, good.reps)
        assertEquals(addDays(NOW, 1), good.due)
        assertEquals(4, schedule(newSrs(NOW), 4, NOW).interval)
    }
}

class ReviewCardTest {
    @Test fun `Bom multiplica o intervalo pela facilidade`() {
        val r = schedule(review(), 3, NOW)
        assertEquals(25, r.interval)
        assertEquals(2.5, r.ease, 1e-9)
    }

    @Test fun `Facil aumenta o intervalo e a facilidade`() {
        val r = schedule(review(), 4, NOW)
        assertEquals(33, r.interval)
        assertEquals(2.65, r.ease, 1e-9)
    }

    @Test fun `Dificil cresce pouco e reduz a facilidade`() {
        val r = schedule(review(), 2, NOW)
        assertEquals(12, r.interval)
        assertEquals(2.35, r.ease, 1e-9)
    }

    @Test fun `Errei conta lapso, reduz o intervalo e volta a aprender`() {
        val r = schedule(review(), 1, NOW)
        assertEquals(LEARNING, r.state)
        assertEquals(1, r.lapses)
        assertEquals(5, r.interval)
        assertEquals(2.3, r.ease, 1e-9)
        assertEquals(NOW + 10 * MIN, r.due)
    }

    @Test fun `a facilidade nunca cai abaixo de 1,3`() {
        assertEquals(1.3, schedule(review(ease = 1.35), 1, NOW).ease, 0.0)
    }

    @Test fun `o intervalo sempre avanca pelo menos 1 dia`() {
        assertEquals(2, schedule(review(interval = 1, ease = 1.3), 2, NOW).interval)
    }

    @Test fun `Dificil menor que Bom menor que Facil em qualquer intervalo e facilidade`() {
        for (ease in listOf(1.3, 2.0, 2.5, 3.0)) {
            for (interval in 1..400) {
                fun at(g: Int) = schedule(review(interval = interval, ease = ease), g, NOW).interval
                assertTrue(at(2) < at(3))
                assertTrue(at(3) < at(4))
            }
        }
    }

    @Test fun `na primeira revisao (1 dia), Dificil 2 d, Bom 3 d, Facil 4 d`() {
        fun at(g: Int) = schedule(review(interval = 1), g, NOW).interval
        assertEquals(listOf(2, 3, 4), listOf(at(2), at(3), at(4)))
    }

    @Test fun `depois de um lapso, Bom volta com o intervalo reduzido`() {
        val lapsed = schedule(review(), 1, NOW)
        val r = schedule(lapsed, 3, NOW + 10 * MIN)
        assertEquals(REVIEW, r.state)
        assertEquals(5, r.interval)
    }
}

class StrictModeTest {
    private fun strict(c: Srs, g: Int, now: Long = NOW) = schedule(c, g, now, STRICT)

    @Test fun `primeiro passo`() {
        val c = newSrs(NOW)
        strict(c, 1).let { assertEquals(LEARNING, it.state); assertEquals(0, it.step); assertEquals(NOW + MIN, it.due) }
        strict(c, 2).let { assertEquals(LEARNING, it.state); assertEquals(NOW + 6 * MIN, it.due) }
        strict(c, 3).let { assertEquals(LEARNING, it.state); assertEquals(1, it.step); assertEquals(NOW + 10 * MIN, it.due) }
        strict(c, 4).let { assertEquals(REVIEW, it.state); assertEquals(4, it.interval); assertEquals(1, it.reps) }
    }

    @Test fun `segundo passo`() {
        val second = strict(newSrs(NOW), 3)
        strict(second, 3).let { assertEquals(REVIEW, it.state); assertEquals(1, it.interval); assertEquals(1, it.reps); assertEquals(0, it.step) }
        strict(second, 1).let { assertEquals(LEARNING, it.state); assertEquals(0, it.step); assertEquals(NOW + MIN, it.due) }
        strict(second, 2).let { assertEquals(LEARNING, it.state); assertEquals(1, it.step); assertEquals(NOW + 10 * MIN, it.due) }
    }

    @Test fun `precisa de dois Bons seguidos e um Errei no meio recomeca a contagem`() {
        var c = newSrs(NOW)
        c = strict(c, 3)
        c = strict(c, 1)
        c = strict(c, 3)
        assertEquals(LEARNING, c.state)
        c = strict(c, 3)
        assertEquals(REVIEW, c.state)
    }

    @Test fun `os botoes mostram a verdade em cada passo`() {
        val c = newSrs(NOW)
        assertEquals(listOf("1 min", "6 min", "10 min", "4 d"), GRADES.map { previewLabels(c, NOW, STRICT).getValue(it) })
        assertEquals(listOf("1 min", "10 min", "1 d", "4 d"), GRADES.map { previewLabels(strict(c, 3), NOW, STRICT).getValue(it) })
    }

    @Test fun `o modo rapido continua igual`() {
        assertEquals(REVIEW, schedule(newSrs(NOW), 3, NOW).state)
        assertEquals(1, schedule(newSrs(NOW), 3, NOW, LearningMode.FAST).interval)
    }

    @Test fun `depois de um lapso o passo e um so, mesmo no rigoroso`() {
        val lapsed = schedule(review(), 1, NOW, STRICT)
        assertEquals(LEARNING, lapsed.state)
        assertEquals(0, lapsed.step)
        val r = schedule(lapsed, 3, NOW + 10 * MIN, STRICT)
        assertEquals(REVIEW, r.state)
        assertEquals(5, r.interval)
    }
}

class DueTest {
    @Test fun `revisao vence pelo dia, aprendizado pelo horario, novo nunca`() {
        assertFalse(isDue(review(due = addDays(NOW, 1)), NOW))
        assertTrue(isDue(review(due = startOfDay(NOW)), NOW))
        assertFalse(isDue(review(state = LEARNING, due = NOW + MIN), NOW))
        assertTrue(isDue(review(state = LEARNING, due = NOW - 1), NOW))
        assertFalse(isDue(newSrs(NOW), NOW))
    }

    @Test fun `formata minutos, dias, meses e anos`() {
        assertEquals("1 min", formatDue(NOW + MIN, NOW))
        assertEquals("3 d", formatDue(addDays(NOW, 3), NOW))
        assertEquals("2 meses", formatDue(addDays(NOW, 60), NOW))
        assertEquals("1,1 anos", formatDue(addDays(NOW, 400), NOW))
        assertEquals("1 ano", formatDue(addDays(NOW, 365), NOW))
    }
}

class GuessTest {
    @Test fun `chute so muda Bom e Facil`() {
        assertEquals(listOf(1, 2, 2, 2), GRADES.map { effectiveGrade(it, guessed = true) })
        assertEquals(GRADES, GRADES.map { effectiveGrade(it, guessed = false) })
    }
}
