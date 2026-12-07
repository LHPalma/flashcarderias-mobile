package io.github.lhpalma.flashcards.core

import io.github.lhpalma.flashcards.core.CardState.LEARNING
import io.github.lhpalma.flashcards.core.CardState.NEW
import io.github.lhpalma.flashcards.core.CardState.REVIEW
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val T = 1_000_000L

private data class S(override val state: CardState, override val due: Long) : Scheduled

private fun cards(vararg rows: Triple<Long, CardState, Long>): Map<Long, Scheduled> =
    rows.associate { (id, state, due) -> id to S(state, due) }

class PickNextTest {
    @Test fun `fila vazia termina`() {
        assertEquals(Next.Done, pickNext(emptyList(), cards(), T))
    }

    @Test fun `novas e de revisao aparecem na ordem da fila`() {
        val c = cards(Triple(1L, NEW, 0L), Triple(2L, REVIEW, 0L))
        assertEquals(Next.Card(1), pickNext(listOf(1, 2), c, T))
        assertEquals(Next.Card(2), pickNext(listOf(2, 1), c, T))
    }

    @Test fun `ficha em aprendizado no prazo e pulada enquanto houver outra`() {
        val c = cards(Triple(1L, LEARNING, T + MIN), Triple(2L, NEW, 0L), Triple(3L, REVIEW, 0L))
        assertEquals(Next.Card(2), pickNext(listOf(1, 2, 3), c, T))
    }

    @Test fun `ficha em aprendizado volta quando o prazo chega`() {
        val c = cards(Triple(1L, LEARNING, T + MIN))
        assertTrue(pickNext(listOf(1), c, T) is Next.Wait)
        assertTrue(pickNext(listOf(1), c, T + MIN - 1) is Next.Wait)
        assertEquals(Next.Card(1), pickNext(listOf(1), c, T + MIN))
    }

    @Test fun `so sobraram fichas esperando`() {
        val c = cards(Triple(1L, LEARNING, T + 6 * MIN), Triple(2L, LEARNING, T + MIN))
        assertEquals(Next.Wait(T + MIN, 2), pickNext(listOf(1, 2), c, T))
    }

    @Test fun `adiantar mostra a que vence primeiro`() {
        val c = cards(Triple(1L, LEARNING, T + 6 * MIN), Triple(2L, LEARNING, T + MIN))
        assertEquals(Next.Card(2), pickNext(listOf(1, 2), c, T, ahead = true))
    }

    @Test fun `adiantar nao muda nada se ja existe ficha disponivel`() {
        val c = cards(Triple(1L, LEARNING, T + MIN), Triple(2L, NEW, 0L))
        assertEquals(Next.Card(2), pickNext(listOf(1, 2), c, T, ahead = true))
    }

    @Test fun `ignora ids sem ficha carregada`() {
        assertEquals(Next.Done, pickNext(listOf(9), cards(), T))
        assertEquals(Next.Card(1), pickNext(listOf(9, 1), cards(Triple(1L, NEW, 0L)), T))
    }

    @Test fun `waitingText`() {
        assertEquals("1 ficha volta em 4 min", waitingText(1, T + 4 * MIN, T))
        assertEquals("3 fichas em espera · a próxima volta em 1 min", waitingText(3, T + MIN, T))
    }

    @Test fun `formatCountdown arredonda para cima e nunca fica negativo`() {
        assertEquals(0 to 43, formatCountdown(42_100))
        assertEquals(1 to 1, formatCountdown(61_000))
        assertEquals(0 to 0, formatCountdown(-5))
    }
}

class InterleaveTest {
    @Test fun `intercala em rodizio e segue com as listas mais longas`() {
        assertEquals(listOf(1, 10, 100, 2, 20, 3), interleave(listOf(listOf(1, 2, 3), listOf(10, 20), listOf(100))))
        assertEquals(emptyList<Int>(), interleave(emptyList<List<Int>>()))
    }

    @Test fun `interleaveBy agrupa por deck em ordem de id`() {
        val items = listOf(2L to "b1", 1L to "a1", 2L to "b2", 1L to "a2", 1L to "a3")
        assertEquals(listOf("a1", "b1", "a2", "b2", "a3"), interleaveBy(items) { it.first }.map { it.second })
    }
}

class LeechTest {
    @Test fun `ficha vira problematica a partir de 6 erros`() {
        assertEquals(listOf(false, false, true, true), listOf(0, 5, 6, 12).map(::isLeech))
    }
}

class PracticeTest {
    @Test fun `no treino Errei vai para o fim da fila e acerto sai`() {
        assertEquals(listOf(2L, 3L, 1L), practiceStep(listOf(1, 2, 3), 1, correct = false))
        assertEquals(listOf(2L, 3L), practiceStep(listOf(1, 2, 3), 1, correct = true))
    }

    @Test fun `modo da rota`() {
        assertEquals(StudyMode.CRAM, StudyMode.fromRoute("cram"))
        assertEquals(StudyMode.DUE, StudyMode.fromRoute(null))
        assertEquals(StudyMode.DUE, StudyMode.fromRoute("???"))
        assertEquals(false, StudyMode.DUE.practice)
        assertEquals(true, StudyMode.MISSED.practice)
    }
}

class SiblingsTest {
    @Test fun `fica a primeira de cada nota e nenhuma das bloqueadas`() {
        val items = listOf(1L to 10L, 2L to 10L, 3L to null, 4L to 20L, 5L to 30L)
        val seen = mutableSetOf(30L)
        assertEquals(listOf(1L, 3L, 4L), skipSiblings(items, { it.second }, seen).map { it.first })
        assertEquals(setOf(10L, 20L, 30L), seen)
    }
}

class StudyProgressTest {
    @Test fun startsAtTheFirstCard() {
        assertEquals(StudyProgress(pos = 1, all = 10, lit = 0, seenLit = 0), studyProgress(0, 0, 0, 10, currentSeen = false))
    }

    @Test fun movesWhileNewCardsAreStillInLearning() {
        // Quatro fichas novas respondidas, todas voltando: nenhuma concluída, mas a quinta é a da vez.
        val p = studyProgress(doneBefore = 0, finished = 0, seen = 4, total = 10, currentSeen = false)
        assertEquals(5, p.pos)
        assertEquals(0, p.lit)
        assertEquals(4, p.seenLit)
    }

    @Test fun aReturningCardDoesNotAdvanceTheCounter() {
        assertEquals(4, studyProgress(0, 1, 4, 10, currentSeen = true).pos)
    }

    @Test fun countsTheDayBeforeThisSession() {
        val p = studyProgress(doneBefore = 5, finished = 2, seen = 3, total = 5, currentSeen = false)
        assertEquals(10, p.all)
        assertEquals(7, p.lit)
        assertEquals(8, p.seenLit)
        assertEquals(9, p.pos)
    }

    @Test fun neverGoesPastTheTotal() {
        val p = studyProgress(0, 9, 10, 10, currentSeen = false)
        assertEquals(10, p.pos)
        assertEquals(10, p.seenLit)
    }
}
