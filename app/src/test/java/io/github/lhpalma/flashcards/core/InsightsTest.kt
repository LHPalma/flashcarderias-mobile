package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class InsightsTest {
    private fun at(d: Int, h: Int = 12, m: Int = 0) = LocalDateTime.of(2026, 12, d, h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun `retencao usa so a primeira resposta do dia de fichas ja aprendidas`() {
        val answers = listOf(
            Answer(1, 1, at(1, 9), 1, wasNew = false), // errou...
            Answer(1, 1, at(1, 9, 5), 3, wasNew = false), // ...e acertou minutos depois: não conta
            Answer(2, 1, at(1), 2, wasNew = false), // Difícil conta como acerto
            Answer(3, 1, at(1), 3, wasNew = true), // primeira vez: não conta
            Answer(1, 1, at(2), 3, wasNew = false), // outro dia: conta
        )
        assertEquals(Retention(2, 3), retentionBy(answers) { listOf("tudo") }.getValue("tudo"))
        assertEquals(67, Retention(2, 3).pct)
    }

    @Test fun `uma resposta conta em todas as chaves da ficha`() {
        val answers = listOf(Answer(1, 1, at(1), 1, false), Answer(2, 1, at(1), 3, false))
        val tags = mapOf(1L to listOf("verbos", "irregulares"), 2L to listOf("verbos"))
        val r = retentionBy(answers) { tags[it.cardId].orEmpty() }
        assertEquals(Retention(1, 2), r.getValue("verbos"))
        assertEquals(Retention(0, 1), r.getValue("irregulares"))
    }

    @Test fun `previsao junta as atrasadas em hoje e ignora as de depois`() {
        val now = at(10)
        val f = forecast(listOf(at(5), at(10, 23), at(11, 1), at(12), at(12), now + 40 * DAY_MS), now, days = 30)
        assertEquals(30, f.size)
        assertEquals(listOf(2, 1, 2), f.take(3))
        assertEquals(5, f.sum())
    }
}
