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

/** O gerador contra um servidor falso no lugar da API: confere o pedido e a leitura da resposta, sem chave real. */
class CardGeneratorTest {
    private lateinit var server: MockWebServer
    private lateinit var generator: CardGenerator

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        generator = CardGenerator(baseUrl = server.url("/").toString().trimEnd('/'))
    }

    @After fun tearDown() = server.shutdown()

    private fun message(text: String, stop: String = "end_turn") = MockResponse()
        .setHeader("content-type", "application/json")
        .setBody(
            """{"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",
                "content":[{"type":"text","text":${JsonPrimitive(text)}}],
                "stop_reason":"$stop","stop_sequence":null,"usage":{"input_tokens":10,"output_tokens":20}}""",
        )

    @Test fun `gera fichas e manda o pedido certo`() = runBlocking {
        server.enqueue(message("""{"cards":[{"type":"basic","front":"Capital da França?","back":"Paris","explanation":"","tags":["geografia"]}]}"""))
        val out = generator.generate("sk-ant-api03-teste", text = "A capital da França é Paris.", pdf = null, count = 10)
        assertTrue(out is CardGenerator.Outcome.Cards)
        assertEquals("Paris", (out as CardGenerator.Outcome.Cards).cards.single().back)

        val req = server.takeRequest()
        assertEquals("/v1/messages", req.requestUrl!!.encodedPath)
        assertEquals("Bearer sk-ant-api03-teste", req.getHeader("Authorization")) // SDKs novos mandam a chave como Bearer
        assertTrue(req.getHeader("anthropic-beta")!!.contains(CardGenerator.FALLBACK_BETA))
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals(CardGenerator.MODEL, body["model"]!!.jsonPrimitive.content)
        assertEquals("default", body["fallbacks"]!!.jsonPrimitive.content)
        assertEquals("json_schema", body["output_config"]!!.jsonObject["format"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        val content = body["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray
        assertTrue(content.toString().contains("A capital da França é Paris."))
    }

    @Test fun `PDF vai como documento em base64`() = runBlocking {
        server.enqueue(message("""{"cards":[{"type":"cloze","front":"{{c1::Paris}} é a capital.","back":"","explanation":"","tags":[]}]}"""))
        generator.generate("k", text = null, pdf = "%PDF-1.4 teste".toByteArray(), count = 5)
        val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        val doc = body["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray[0].jsonObject
        assertEquals("document", doc["type"]!!.jsonPrimitive.content)
        assertEquals("application/pdf", doc["source"]!!.jsonObject["media_type"]!!.jsonPrimitive.content)
    }

    @Test fun `recusa e chave invalida viram mensagens claras`() = runBlocking {
        server.enqueue(message("", stop = "refusal"))
        val refused = generator.generate("k", text = "x", pdf = null, count = 5)
        assertTrue((refused as CardGenerator.Outcome.Failed).message.contains("não quis"))

        server.enqueue(
            MockResponse().setResponseCode(401).setHeader("content-type", "application/json")
                .setBody("""{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""),
        )
        val unauthorized = generator.generate("errada", text = "x", pdf = null, count = 5)
        assertTrue((unauthorized as CardGenerator.Outcome.Failed).message.contains("Chave da API inválida"))
    }
}
