// Recorte de imagem: o retângulo escolhido e como ele muda ao arrastar e ao girar. Lógica pura, sem Android.
package io.github.lhpalma.flashcards.core

import kotlin.math.abs
import kotlin.math.roundToInt

/** Retângulo do recorte em frações da imagem (0 a 1), já na imagem girada. */
data class Crop(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val isFull: Boolean get() = left <= 0f && top <= 0f && right >= 1f && bottom >= 1f

    /** O recorte em pixels de uma imagem [w]×[h]: x, y, largura e altura (pelo menos 1 px, dentro da imagem). */
    fun pixels(w: Int, h: Int): IntArray {
        val x = (left * w).roundToInt().coerceIn(0, w - 1)
        val y = (top * h).roundToInt().coerceIn(0, h - 1)
        val cw = ((right * w).roundToInt() - x).coerceIn(1, w - x)
        val ch = ((bottom * h).roundToInt() - y).coerceIn(1, h - y)
        return intArrayOf(x, y, cw, ch)
    }

    /** O mesmo recorte depois de girar a imagem 90° no sentido horário: o ponto (x, y) vai para (1 − y, x). */
    fun rotated(): Crop = Crop(left = 1f - bottom, top = left, right = 1f - top, bottom = right)
}

/** O que o dedo arrasta: um dos cantos ou o recorte inteiro. */
enum class CropHandle { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, MOVE }

/**
 * O que está sob o dedo em ([x], [y]), em frações da imagem: o canto mais perto, se estiver a até [slopX]/[slopY]
 * dele; senão o recorte inteiro, se o toque for dentro; senão nada.
 */
fun Crop.handleAt(x: Float, y: Float, slopX: Float, slopY: Float): CropHandle? {
    val corners = listOf(
        CropHandle.TOP_LEFT to (left to top),
        CropHandle.TOP_RIGHT to (right to top),
        CropHandle.BOTTOM_LEFT to (left to bottom),
        CropHandle.BOTTOM_RIGHT to (right to bottom),
    )
    val near = corners
        .filter { (_, p) -> abs(p.first - x) <= slopX && abs(p.second - y) <= slopY }
        .minByOrNull { (_, p) -> abs(p.first - x) / slopX + abs(p.second - y) / slopY }
    return near?.first ?: if (x in left..right && y in top..bottom) CropHandle.MOVE else null
}

/**
 * O recorte depois de arrastar [handle] por ([dx], [dy]), em frações da imagem. Fica dentro da imagem e com pelo
 * menos [min] de largura e de altura; arrastar o recorte inteiro não muda o tamanho dele.
 */
fun Crop.drag(handle: CropHandle, dx: Float, dy: Float, min: Float = 0.08f): Crop = when (handle) {
    CropHandle.MOVE -> {
        val mx = dx.coerceIn(-left, 1f - right)
        val my = dy.coerceIn(-top, 1f - bottom)
        Crop(left + mx, top + my, right + mx, bottom + my)
    }
    CropHandle.TOP_LEFT -> copy(left = (left + dx).coerceIn(0f, right - min), top = (top + dy).coerceIn(0f, bottom - min))
    CropHandle.TOP_RIGHT -> copy(right = (right + dx).coerceIn(left + min, 1f), top = (top + dy).coerceIn(0f, bottom - min))
    CropHandle.BOTTOM_LEFT -> copy(left = (left + dx).coerceIn(0f, right - min), bottom = (bottom + dy).coerceIn(top + min, 1f))
    CropHandle.BOTTOM_RIGHT -> copy(right = (right + dx).coerceIn(left + min, 1f), bottom = (bottom + dy).coerceIn(top + min, 1f))
}
