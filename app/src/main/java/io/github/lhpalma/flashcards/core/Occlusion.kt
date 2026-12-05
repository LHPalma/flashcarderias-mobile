// Oclusão de imagem: regiões escondidas numa imagem, cada grupo vira uma ficha. Lógica pura, sem Android.
package io.github.lhpalma.flashcards.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Uma região escondida, em frações da imagem (0 a 1). Regiões com o mesmo [n] formam uma ficha só (somem e voltam
 * juntas). [label] é a resposta (o que está escondido), opcional.
 */
@Serializable
data class OcclusionMask(val n: Int, val left: Float, val top: Float, val right: Float, val bottom: Float, val label: String = "")

/**
 * As regiões da nota. Com [hideAll], na frente todas as regiões ficam escondidas e a da vez fica destacada (adivinhe
 * esta, sem pista das outras); sem, só a da vez fica escondida.
 */
@Serializable
data class Occlusion(val masks: List<OcclusionMask> = emptyList(), val hideAll: Boolean = true) {
    /** Números das fichas, em ordem. */
    val numbers: List<Int> get() = masks.map { it.n }.distinct().sorted()

    /** A resposta da ficha [n]: os rótulos das regiões dela (vazio se nenhuma tiver rótulo). */
    fun answer(n: Int): String =
        masks.filter { it.n == n }.map { it.label.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(" / ")

    /** Próximo número livre (para uma região nova virar ficha nova). */
    val nextNumber: Int get() = (masks.maxOfOrNull { it.n } ?: 0) + 1

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Lê o texto guardado na nota; vazio ou inválido vira oclusão sem regiões. */
        fun parse(text: String): Occlusion =
            if (text.isBlank()) Occlusion() else runCatching { json.decodeFromString(serializer(), text) }.getOrDefault(Occlusion())
    }
}

/** Uma região nova arrastada de ([x0], [y0]) até ([x1], [y1]), em frações da imagem, já dentro dela. */
fun occlusionRect(n: Int, x0: Float, y0: Float, x1: Float, y1: Float): OcclusionMask = OcclusionMask(
    n,
    minOf(x0, x1).coerceIn(0f, 1f), minOf(y0, y1).coerceIn(0f, 1f),
    maxOf(x0, x1).coerceIn(0f, 1f), maxOf(y0, y1).coerceIn(0f, 1f),
)

/** A região mais de cima (a última desenhada) que contém o ponto ([x], [y]), ou -1. */
fun Occlusion.maskAt(x: Float, y: Float): Int = masks.indexOfLast { x in it.left..it.right && y in it.top..it.bottom }

/**
 * As fichas da oclusão, com texto simples (o que a lista, o app web e o Anki leem): a frente é a imagem ([front],
 * que traz o `![...](arquivo)`) e a pergunta; o verso, a resposta e o texto extra.
 */
fun occlusionFaces(front: String, back: String, occlusion: Occlusion): List<NoteFace> = occlusion.numbers.map { n ->
    val answer = occlusion.answer(n).ifEmpty { "região $n" }
    NoteFace(n, "$front\nO que está escondido em $n?", if (back.isNotBlank()) "$answer\n\n$back" else answer)
}
