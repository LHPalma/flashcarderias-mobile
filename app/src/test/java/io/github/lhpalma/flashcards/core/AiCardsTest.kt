package io.github.lhpalma.flashcards.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCardsTest {
    @Test fun `le fichas basicas e de lacuna, descarta as invalidas e as repetidas`() {
        val json = """
            {"cards":[
              {"type":"basic","front":"Qual o maior osso?","back":"Fêmur","explanation":"Fica na coxa.","tags":["Ossos","anatomia humana"]},
              {"type":"cloze","front":"A mitocôndria produz {{ATP}}.","back":"","explanation":"","tags":[]},
              {"type":"cloze","front":"Sem lacuna nenhuma","back":"","explanation":"","tags":[]},
              {"type":"basic","front":"Pergunta sem resposta","back":" ","explanation":"","tags":[]},
              {"type":"basic","front":"Qual o maior osso?","back":"Repetida","explanation":"","tags":[]}
            ]}
        """.trimIndent()
        val cards = parseAiCards(json)
        assertEquals(2, cards.size)
        assertEquals(ParsedCard("Qual o maior osso?", "Fêmur", listOf("ossos", "anatomia-humana"), "Fica na coxa."), cards[0])
        assertEquals("A mitocôndria produz {{c1::ATP}}.", cards[1].front) // lacuna numerada no formato do Anki
    }

    @Test fun `esquema exige todos os campos e nada alem deles`() {
        @Suppress("UNCHECKED_CAST")
        val item = ((AI_CARDS_SCHEMA["properties"] as Map<String, Any>)["cards"] as Map<String, Any>)["items"] as Map<String, Any>
        assertEquals(false, item["additionalProperties"])
        assertEquals(listOf("type", "front", "back", "explanation", "tags"), item["required"])
        assertEquals(false, AI_CARDS_SCHEMA["additionalProperties"])
    }

    @Test fun `pedido respeita os limites de quantidade`() {
        assertTrue(aiRequest(3, hasPdf = false).contains("até $AI_MIN_CARDS fichas"))
        assertTrue(aiRequest(500, hasPdf = true).contains("até $AI_MAX_CARDS fichas"))
        assertTrue(aiRequest(20, hasPdf = true).contains("PDF"))
    }
}
