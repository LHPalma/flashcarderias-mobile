package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ExamTest {
    private fun at(d: Int, h: Int = 12) = LocalDateTime.of(2026, 12, d, h, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val now = at(1)
    private val exam = at(11, 9) // daqui a 10 dias

    @Test fun `dias ate a prova`() {
        assertEquals(10, daysUntil(now, exam))
        assertEquals(0, daysUntil(at(11, 20), exam))
        assertEquals(-1, daysUntil(at(12), exam))
    }

    @Test fun `prazo depois da prova fica para no maximo metade dos dias que faltam`() {
        assertEquals(addDays(now, 5), capForExam(addDays(now, 30), now, exam))
        assertEquals(addDays(now, 3), capForExam(addDays(now, 3), now, exam)) // já cai antes: não muda
        assertEquals(addDays(now, 30), capForExam(addDays(now, 30), now, null)) // sem prova
        assertEquals(addDays(at(10), 20), capForExam(addDays(at(10), 20), at(10), exam)) // prova amanhã: prazo normal
    }

    @Test fun `revisoes apertam ate a vespera e nenhuma passa da prova`() {
        // Simula respostas "Bom" com intervalos longos: cada revisão cai antes da prova até a véspera.
        var t = now
        val days = mutableListOf<Int>()
        while (daysUntil(t, exam) > 1) {
            t = capForExam(addDays(t, 60), t, exam)
            days += daysUntil(t, exam)
        }
        assertEquals(listOf(5, 3, 2, 1), days)
    }

    @Test fun `limite de novas sobe o bastante para ver todas antes da prova`() {
        assertEquals(10, examNewBudget(10, 50, now, exam)) // 50 em 10 dias: 5/dia, o limite normal já basta
        assertEquals(20, examNewBudget(10, 200, now, exam))
        assertEquals(10, examNewBudget(10, 200, now, null))
        assertEquals(10, examNewBudget(10, 200, at(11), exam)) // dia da prova
    }

    @Test fun `ao marcar a prova, as revisoes de depois sao espalhadas ate a vespera`() {
        val dues = listOf(addDays(now, 2), addDays(now, 40), addDays(now, 15), addDays(now, 12))
        val out = spreadBeforeExam(dues, now, exam)
        assertEquals(addDays(now, 2), out[0])
        assertEquals(listOf(addDays(now, 0), addDays(now, 1), addDays(now, 2)), listOf(out[3], out[2], out[1]))
        assertTrue(out.all { it < startOfDay(exam) })
    }
}
