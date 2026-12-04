// Gerar fichas com IA: o que pedir ao modelo e como ler a resposta. Lógica pura, sem rede.
package io.github.lhpalma.flashcards.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val AI_MIN_CARDS = 5
const val AI_MAX_CARDS = 50

/** Uma ficha sugerida pelo modelo, no formato da saída estruturada. */
@Serializable
data class AiCard(
    val type: String, // "basic" ou "cloze"
    val front: String,
    val back: String = "",
    val explanation: String = "",
    val tags: List<String> = emptyList(),
)

@Serializable
data class AiCards(val cards: List<AiCard>)

/** Esquema JSON da resposta (saída estruturada: o modelo é obrigado a seguir). */
val AI_CARDS_SCHEMA: Map<String, Any> = mapOf(
    "type" to "object",
    "properties" to mapOf(
        "cards" to mapOf(
            "type" to "array",
            "items" to mapOf(
                "type" to "object",
                "properties" to mapOf(
                    "type" to mapOf("type" to "string", "enum" to listOf("basic", "cloze")),
                    "front" to mapOf("type" to "string"),
                    "back" to mapOf("type" to "string"),
                    "explanation" to mapOf("type" to "string"),
                    "tags" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                ),
                "required" to listOf("type", "front", "back", "explanation", "tags"),
                "additionalProperties" to false,
            ),
        ),
    ),
    "required" to listOf("cards"),
    "additionalProperties" to false,
)

val AI_SYSTEM = """
Você cria fichas de estudo para repetição espaçada a partir do material que a pessoa envia.

Boas fichas testam uma ideia de cada vez: a frente é uma pergunta clara, que tem uma resposta só, e o verso é curto.
Use "basic" para perguntas e respostas. Use "cloze" para definições, enumerações e frases que valem decorar como estão:
nesse caso, "front" é o texto com os trechos escondidos no formato {{c1::trecho}}, {{c2::outro trecho}} (cada número vira
uma ficha) e "back" fica vazio ou traz a fonte. Em "explanation", escreva o porquê ou um contexto curto quando ajudar a
entender a resposta; senão, deixe vazio. Em "tags", use uma ou duas palavras curtas, em minúsculas, sobre o assunto.

Escreva no idioma do material. Use só o que está no material: não acrescente fatos de fora. Priorize o que é importante
para entender o assunto, não detalhes soltos.
""".trimIndent()

/** Pedido do usuário: quantas fichas, no máximo. */
fun aiRequest(count: Int, hasPdf: Boolean): String {
    val n = count.coerceIn(AI_MIN_CARDS, AI_MAX_CARDS)
    val source = if (hasPdf) "o PDF acima" else "o texto acima"
    return "Crie até $n fichas a partir d$source. Se o material for curto, crie menos: não repita a mesma ideia."
}

private val json = Json { ignoreUnknownKeys = true }

/**
 * Lê a resposta do modelo e devolve as fichas prontas para entrar no deck. Descarta as vazias, as de lacuna sem
 * lacuna e as repetidas; numera as lacunas no formato do Anki.
 */
fun parseAiCards(text: String): List<ParsedCard> {
    val seen = HashSet<String>()
    return json.decodeFromString(AiCards.serializer(), text).cards.mapNotNull { c ->
        val tags = c.tags.map { it.trim().lowercase().replace(Regex("\\s+"), "-") }.filter { it.isNotEmpty() }.distinct()
        val card = when (c.type) {
            "cloze" -> if (hasCloze(c.front)) ParsedCard(normalizeCloze(c.front.trim()), c.back.trim(), tags, c.explanation.trim()) else null
            else -> if (c.front.isNotBlank() && c.back.isNotBlank()) ParsedCard(c.front.trim(), c.back.trim(), tags, c.explanation.trim()) else null
        }
        card?.takeIf { seen.add(it.front) }
    }
}
