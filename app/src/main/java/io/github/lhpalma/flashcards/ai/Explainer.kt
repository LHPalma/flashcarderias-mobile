package io.github.lhpalma.flashcards.ai

import com.anthropic.errors.AnthropicException
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams
import io.github.lhpalma.flashcards.core.AI_EXPLAIN_SYSTEM
import io.github.lhpalma.flashcards.core.cleanExplanation
import io.github.lhpalma.flashcards.core.explainRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration

/**
 * "Explicar com IA" no modo aprender: pede ao Claude uma explicação curta da ficha. É opcional: a explicação
 * escrita na própria ficha vem primeiro, e esta chamada só acontece quando a pessoa toca no botão (com a chave dela).
 */
class Explainer(private val baseUrl: String? = null) {
    sealed interface Outcome {
        data class Text(val text: String) : Outcome
        data class Failed(val message: String) : Outcome
    }

    suspend fun explain(apiKey: String, front: String, back: String, deck: String?, tags: List<String>): Outcome = withContext(Dispatchers.IO) {
        val client = aiClient(apiKey, baseUrl, Duration.ofMinutes(2))
        try {
            val params = MessageCreateParams.builder()
                .model(CardGenerator.MODEL)
                .maxTokens(2000L)
                .addBeta(CardGenerator.FALLBACK_BETA)
                .fallbacksDefault()
                .system(AI_EXPLAIN_SYSTEM)
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.LOW).build()) // texto curto: resposta rápida
                .addUserMessage(explainRequest(front, back, deck, tags))
                .build()
            val message = client.beta().messages().create(params)
            if (message.stopReason().orElse(null) == BetaStopReason.REFUSAL) {
                return@withContext Outcome.Failed("O modelo não quis explicar esta ficha.")
            }
            val text = cleanExplanation(message.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString(""))
            if (text.isBlank()) Outcome.Failed("A resposta veio vazia. Tente de novo.") else Outcome.Text(text)
        } catch (e: AnthropicException) {
            Outcome.Failed(aiFailure(e, "A API recusou o pedido"))
        } finally {
            client.close()
        }
    }
}
