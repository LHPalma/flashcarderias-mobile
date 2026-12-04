package io.github.lhpalma.flashcards.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicException
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.BadRequestException
import com.anthropic.errors.InternalServerException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import java.time.Duration

/** Cliente da API com a chave dos Ajustes. [baseUrl] existe para os testes (servidor falso). */
internal fun aiClient(apiKey: String, baseUrl: String?, timeout: Duration): AnthropicClient =
    AnthropicOkHttpClient.builder()
        .apiKey(apiKey)
        .apply { baseUrl?.let { baseUrl(it) } }
        .timeout(timeout)
        .build()

/** Mensagem para a pessoa quando a chamada à API falha. [badRequest] explica o erro 400 no contexto de quem chamou. */
internal fun aiFailure(e: AnthropicException, badRequest: String): String = when (e) {
    is UnauthorizedException -> "Chave da API inválida. Confira a chave em Ajustes."
    is PermissionDeniedException -> "Esta chave não tem permissão para usar o modelo."
    is RateLimitException -> "Limite de uso da API atingido. Tente de novo em alguns minutos."
    is BadRequestException -> "$badRequest: ${e.message}"
    is InternalServerException -> "O serviço está instável agora. Tente de novo em instantes."
    is AnthropicServiceException -> {
        val billing = e.type().map { it.toString().contains("billing", ignoreCase = true) }.orElse(false)
        if (billing) "Sem créditos na conta da Anthropic." else "Erro da API (${e.statusCode()}): ${e.message}"
    }
    is AnthropicIoException -> "Sem conexão com a API. Confira a internet e tente de novo."
    else -> "Erro ao falar com a API: ${e.message}"
}
