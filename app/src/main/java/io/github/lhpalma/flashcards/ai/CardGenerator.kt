package io.github.lhpalma.flashcards.ai

import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.BadRequestException
import com.anthropic.errors.InternalServerException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.messages.BetaBase64PdfSource
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaRequestDocumentBlock
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams
import io.github.lhpalma.flashcards.core.AI_CARDS_SCHEMA
import io.github.lhpalma.flashcards.core.AI_SYSTEM
import io.github.lhpalma.flashcards.core.ParsedCard
import io.github.lhpalma.flashcards.core.aiRequest
import io.github.lhpalma.flashcards.core.parseAiCards
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.util.Base64

/**
 * Gera fichas com o Claude a partir de um texto ou de um PDF. Usa a chave da API que a pessoa informou nos Ajustes;
 * o material só sai do aparelho quando ela toca em "Gerar". [baseUrl] existe para os testes (servidor falso).
 */
class CardGenerator(private val baseUrl: String? = null) {
    sealed interface Outcome {
        data class Cards(val cards: List<ParsedCard>) : Outcome
        data class Failed(val message: String) : Outcome
    }

    suspend fun generate(apiKey: String, text: String?, pdf: ByteArray?, count: Int): Outcome = withContext(Dispatchers.IO) {
        val client = AnthropicOkHttpClient.builder()
            .apiKey(apiKey)
            .apply { baseUrl?.let { baseUrl(it) } }
            .timeout(Duration.ofMinutes(5)) // material longo pode levar alguns minutos
            .build()
        try {
            val content = buildList {
                if (pdf != null) {
                    val data = Base64.getEncoder().encodeToString(pdf) // sem quebras de linha, como a API pede
                    add(BetaContentBlockParam.ofDocument(BetaRequestDocumentBlock.builder().source(BetaBase64PdfSource.builder().data(data).build()).build()))
                }
                if (!text.isNullOrBlank()) add(BetaContentBlockParam.ofText("<material>\n$text\n</material>"))
                add(BetaContentBlockParam.ofText(aiRequest(count, pdf != null)))
            }
            val params = MessageCreateParams.builder()
                .model(MODEL)
                .maxTokens(16000L)
                // Se o modelo recusar o pedido, a API tenta outro modelo sozinha (fallback no servidor).
                .addBeta(FALLBACK_BETA)
                .fallbacksDefault()
                .system(AI_SYSTEM)
                .outputConfig(
                    BetaOutputConfig.builder()
                        .effort(BetaOutputConfig.Effort.MEDIUM)
                        .format(BetaJsonOutputFormat.builder().schema(schema()).build())
                        .build(),
                )
                .addUserMessageOfContentBlockParams(content)
                .build()

            val message = client.beta().messages().create(params)
            when (message.stopReason().orElse(null)) {
                BetaStopReason.REFUSAL -> return@withContext Outcome.Failed("O modelo não quis gerar fichas para esse material.")
                BetaStopReason.MAX_TOKENS -> return@withContext Outcome.Failed("O material rendeu mais do que cabe numa resposta. Tente um trecho menor ou menos fichas.")
                else -> Unit
            }
            val json = message.content().mapNotNull { block -> block.text().orElse(null)?.text() }.joinToString("")
            val cards = runCatching { parseAiCards(json) }.getOrNull()
                ?: return@withContext Outcome.Failed("A resposta veio num formato inesperado. Tente de novo.")
            if (cards.isEmpty()) Outcome.Failed("Não saíram fichas desse material.") else Outcome.Cards(cards)
        } catch (e: UnauthorizedException) {
            Outcome.Failed("Chave da API inválida. Confira a chave em Ajustes.")
        } catch (e: PermissionDeniedException) {
            Outcome.Failed("Esta chave não tem permissão para usar o modelo.")
        } catch (e: RateLimitException) {
            Outcome.Failed("Limite de uso da API atingido. Tente de novo em alguns minutos.")
        } catch (e: BadRequestException) {
            Outcome.Failed("A API recusou o pedido (o PDF pode ser grande demais): ${e.message}")
        } catch (e: InternalServerException) {
            Outcome.Failed("O serviço está instável agora. Tente de novo em instantes.")
        } catch (e: AnthropicServiceException) {
            val billing = e.errorType().map { it.toString().contains("billing", ignoreCase = true) }.orElse(false)
            Outcome.Failed(if (billing) "Sem créditos na conta da Anthropic." else "Erro da API (${e.statusCode()}): ${e.message}")
        } catch (e: AnthropicIoException) {
            Outcome.Failed("Sem conexão com a API. Confira a internet e tente de novo.")
        } finally {
            client.close()
        }
    }

    private fun schema(): BetaJsonOutputFormat.Schema =
        BetaJsonOutputFormat.Schema.builder().apply {
            for ((k, v) in AI_CARDS_SCHEMA) putAdditionalProperty(k, JsonValue.from(v))
        }.build()

    companion object {
        const val MODEL = "claude-opus-5-5"
        const val FALLBACK_BETA = "server-side-fallback-2026-07-01"
    }
}
