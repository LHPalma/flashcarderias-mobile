package io.github.lhpalma.flashcards.ai

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** "Explicar com IA" contra um servidor falso: o pedido e a leitura da resposta, sem chave real. */
class ExplainerTest {
    private lateinit var server: MockWebServer
    private lateinit var explainer: Explainer

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        explainer = Explainer(baseUrl = server.url("/").toString().trimEnd('/'))
    }

    @After fun tearDown() = server.shutdown()

    private fun message(text: String, stop: String = "end_turn") = MockResponse()
        .setHeader("content-type", "application/json")
        .setBody(
            """{"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",
                "content":[{"type":"text","text":${JsonPrimitive(text)}}],
                "stop_reason":"$stop","stop_sequence":null,"usage":{"input_tokens":10,"output_tokens":20}}""",
        )

    @Test fun `explica a ficha e manda o pedido certo`() = runBlocking {
        server.enqueue(message("**Merci** é o agradecimento padrão em francês."))
        val out = explainer.explain("sk-ant-api03-teste", "merci", "obrigado", "Francês", listOf("saudações"))
        assertEquals(Explainer.Outcome.Text("Merci é o agradecimento padrão em francês."), out)

        val req = server.takeRequest()
        assertEquals("/v1/messages", req.requestUrl!!.encodedPath)
        assertEquals("Bearer sk-ant-api03-teste", req.getHeader("Authorization"))
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals(CardGenerator.MODEL, body["model"]!!.jsonPrimitive.content)
        assertEquals("low", body["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        val user = body["messages"]!!.jsonArray[0].jsonObject["content"].toString()
        assertTrue(user, user.contains("Pergunta: merci") && user.contains("Resposta: obrigado") && user.contains("Deck: Francês"))
        assertTrue(body["system"].toString().contains("Não sei"))
    }

    @Test fun `recusa e chave invalida viram mensagens claras`() = runBlocking {
        server.enqueue(message("", stop = "refusal"))
        assertEquals(Explainer.Outcome.Failed("O modelo não quis explicar esta ficha."), explainer.explain("k", "a", "b", null, emptyList()))
        server.enqueue(
            MockResponse().setResponseCode(401).setHeader("content-type", "application/json")
                .setBody("""{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""),
        )
        assertEquals(Explainer.Outcome.Failed("Chave da API inválida. Confira a chave em Ajustes."), explainer.explain("k", "a", "b", null, emptyList()))
    }
}
