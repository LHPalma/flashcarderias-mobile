package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OcclusionTest {
    private val occ = Occlusion(
        listOf(
            OcclusionMask(1, 0.1f, 0.1f, 0.3f, 0.2f, "fêmur"),
            OcclusionMask(2, 0.5f, 0.5f, 0.7f, 0.6f, "tíbia"),
            OcclusionMask(2, 0.6f, 0.7f, 0.8f, 0.8f, "tíbia"),
            OcclusionMask(4, 0.0f, 0.9f, 0.1f, 1.0f),
        ),
    )

    @Test fun groupsBecomeCards() {
        assertEquals(listOf(1, 2, 4), occ.numbers)
        assertEquals("tíbia", occ.answer(2)) // regiões do mesmo grupo com o mesmo rótulo: uma resposta só
        assertEquals("", occ.answer(4))
        assertEquals(5, occ.nextNumber)
        assertEquals(1, Occlusion().nextNumber)
    }

    @Test fun jsonRoundTripAndBadInput() {
        assertEquals(occ, Occlusion.parse(occ.toJson()))
        assertEquals(Occlusion(), Occlusion.parse(""))
        assertEquals(Occlusion(), Occlusion.parse("{quebrado"))
        assertFalse(Occlusion.parse("""{"masks":[],"hideAll":false,"novo":1}""").hideAll) // campo desconhecido não quebra
    }

    @Test fun facesHaveTextForListsAndAnki() {
        val faces = noteFaces(NoteType.OCCLUSION, "![esqueleto](e.png)", "Ossos da perna", reverse = false, masks = occ.toJson())
        assertEquals(listOf(1, 2, 4), faces.map { it.ord })
        assertEquals("![esqueleto](e.png)\nO que está escondido em 2?", faces[1].front)
        assertEquals("tíbia\n\nOssos da perna", faces[1].back)
        assertEquals("região 4\n\nOssos da perna", faces[2].back)
        assertTrue(noteFaces(NoteType.OCCLUSION, "![](e.png)", "", false, "").isEmpty())
    }

    @Test fun drawingAndHitting() {
        assertEquals(OcclusionMask(3, 0.2f, 0.1f, 0.6f, 1f), occlusionRect(3, 0.6f, 1.4f, 0.2f, 0.1f))
        assertEquals(0, occ.maskAt(0.2f, 0.15f))
        assertEquals(2, occ.maskAt(0.65f, 0.75f))
        assertEquals(-1, occ.maskAt(0.95f, 0.05f))
        // Sobrepostas: vale a de cima (a última desenhada).
        val over = Occlusion(listOf(OcclusionMask(1, 0f, 0f, 1f, 1f), OcclusionMask(2, 0.4f, 0.4f, 0.6f, 0.6f)))
        assertEquals(1, over.maskAt(0.5f, 0.5f))
    }
}
