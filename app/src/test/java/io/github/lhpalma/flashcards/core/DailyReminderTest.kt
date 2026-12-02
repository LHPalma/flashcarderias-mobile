package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class DailyReminderTest {
    private fun at(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, d, h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun `proximo lembrete hoje se ainda nao passou, senao amanha`() {
        assertEquals(at(2, 20), nextReminderAt(at(2, 9), 20, 0))
        assertEquals(at(3, 20), nextReminderAt(at(2, 20), 20, 0))
        assertEquals(at(3, 8, 30), nextReminderAt(at(2, 21), 8, 30))
    }

    @Test fun `so avisa perto do horario escolhido`() {
        assertTrue(shouldNotifyNow(at(2, 20), 20, 0))
        assertTrue(shouldNotifyNow(at(2, 19, 50), 20, 0)) // o Android adiantou um pouco
        assertTrue(shouldNotifyNow(at(2, 22, 30), 20, 0)) // atrasou, mas ainda vale
        assertFalse(shouldNotifyNow(at(2, 23, 30), 20, 0)) // tarde demais
        assertFalse(shouldNotifyNow(at(2, 3), 20, 0)) // madrugada
    }

    @Test fun `textos`() {
        assertEquals("1 ficha para revisar hoje", reminderText(1))
        assertEquals("23 fichas para revisar hoje", reminderText(23))
        assertEquals("08:05", clockText(8, 5))
    }
}
