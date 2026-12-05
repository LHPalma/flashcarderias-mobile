package io.github.lhpalma.flashcards.ui.screens

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.lhpalma.flashcards.core.Block
import io.github.lhpalma.flashcards.core.Occlusion
import io.github.lhpalma.flashcards.core.OcclusionMask
import io.github.lhpalma.flashcards.core.blocks
import io.github.lhpalma.flashcards.core.maskAt
import io.github.lhpalma.flashcards.core.occlusionRect
import io.github.lhpalma.flashcards.ui.components.Chip
import io.github.lhpalma.flashcards.ui.components.FieldLabel
import io.github.lhpalma.flashcards.ui.components.Hint
import io.github.lhpalma.flashcards.ui.components.Key
import io.github.lhpalma.flashcards.ui.components.KeyVariant
import io.github.lhpalma.flashcards.ui.components.LcdField
import io.github.lhpalma.flashcards.ui.components.OcclusionImage
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import io.github.lhpalma.flashcards.ui.theme.Type

/** A primeira imagem do texto: arquivo e descrição. */
fun firstImage(text: String): Block.Image? = blocks(listOf(text to false)).filterIsInstance<Block.Image>().firstOrNull()

/**
 * Editor da oclusão de imagem: [image] é o `![descrição](arquivo)` da nota e [occlusion] as regiões. Arrastar numa
 * parte livre da imagem cobre uma região nova (que vira uma ficha nova); tocar numa região a escolhe, e arrastar a
 * move. A região escolhida ganha rótulo (a resposta), número de ficha (regiões com o mesmo número são uma ficha só)
 * e pode ser excluída.
 */
@Composable
fun OcclusionEditor(image: String, occlusion: Occlusion, onChange: (Occlusion) -> Unit, onPickImage: () -> Unit) {
    val img = remember(image) { firstImage(image) }
    var selected by remember { mutableStateOf(-1) }
    // Os gestos leem sempre o estado mais novo (o pointerInput não reinicia a cada mudança).
    val current by rememberUpdatedState(occlusion)
    val change by rememberUpdatedState(onChange)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FieldLabel("Imagem")
        if (img == null) {
            Key("▣ Escolher imagem", onPickImage, Modifier.fillMaxWidth())
            Hint("Escolha a imagem (um mapa, um diagrama, uma lâmina) e cubra as partes que quer lembrar.")
        } else {
            OcclusionImage(img.file, img.alt, occlusion, target = null, reveal = false, maxHeight = 380.dp, selected = selected, zoomable = false) {
                androidx.compose.foundation.layout.Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume()
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val x0 = down.position.x / w
                                val y0 = down.position.y / h
                                val hit = current.maskAt(x0, y0)
                                if (hit >= 0) {
                                    // Toque numa região: escolhe; arrastar move.
                                    selected = hit
                                    drag(down.id) { c ->
                                        val d = c.positionChange()
                                        c.consume()
                                        val m = current.masks.getOrNull(hit) ?: return@drag
                                        val dx = (d.x / w).coerceIn(-m.left, 1f - m.right)
                                        val dy = (d.y / h).coerceIn(-m.top, 1f - m.bottom)
                                        change(current.copy(masks = current.masks.toMutableList().also {
                                            it[hit] = m.copy(left = m.left + dx, right = m.right + dx, top = m.top + dy, bottom = m.bottom + dy)
                                        }))
                                    }
                                } else {
                                    // Arrastar numa parte livre: região nova, do tamanho do arrasto.
                                    val n = current.nextNumber
                                    val before = current
                                    var m: OcclusionMask? = null // a região em desenho (o estado só se atualiza no próximo quadro)
                                    drag(down.id) { c ->
                                        c.consume()
                                        val mask = occlusionRect(n, x0, y0, c.position.x / w, c.position.y / h)
                                        m = mask
                                        change(before.copy(masks = before.masks + mask))
                                    }
                                    when {
                                        m == null -> selected = -1 // só um toque: solta a escolha
                                        m.right - m.left < 0.02f || m.bottom - m.top < 0.02f -> {
                                            change(before) // pequena demais para ser de propósito
                                            selected = -1
                                        }
                                        else -> selected = before.masks.size
                                    }
                                }
                            }
                        },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val cards = occlusion.numbers.size
                Text(
                    if (cards == 1) "1 ficha" else "$cards fichas",
                    style = Type.mono(13.sp, 0.08.em),
                    color = LocalLcd.current.muted,
                    modifier = Modifier.weight(1f),
                )
                Key("Trocar imagem", onPickImage, variant = KeyVariant.OUTLINE)
            }
            Hint("Arraste sobre a imagem para cobrir uma região. Toque numa região para escolher; arraste para mover.")
            val m = occlusion.masks.getOrNull(selected)
            if (m != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FieldLabel("Região escolhida · ficha ${m.n}")
                    LcdField(
                        "Resposta (opcional)",
                        m.label,
                        { v -> onChange(occlusion.copy(masks = occlusion.masks.toMutableList().also { it[selected] = m.copy(label = v) })) },
                        style = Type.mono(17.sp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        fun setN(n: Int) = onChange(occlusion.copy(masks = occlusion.masks.toMutableList().also { it[selected] = m.copy(n = n) }))
                        Key("− Ficha", { setN(m.n - 1) }, Modifier.weight(1f), KeyVariant.OUTLINE, enabled = m.n > 1)
                        Key("+ Ficha", { setN(m.n + 1) }, Modifier.weight(1f), KeyVariant.OUTLINE, enabled = m.n < occlusion.nextNumber)
                        Key("Excluir", {
                            onChange(occlusion.copy(masks = occlusion.masks.filterIndexed { i, _ -> i != selected }))
                            selected = -1
                        }, Modifier.weight(1f), KeyVariant.OUTLINE)
                    }
                    Hint("Regiões com o mesmo número de ficha somem e aparecem juntas, numa ficha só.")
                }
            }
            Spacer(Modifier)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Esconder as outras regiões", occlusion.hideAll) { onChange(occlusion.copy(hideAll = !occlusion.hideAll)) }
                Hint(
                    if (occlusion.hideAll) "Na pergunta, todas as regiões ficam cobertas e a da vez fica destacada."
                    else "Na pergunta, só a região da vez fica coberta; as outras aparecem.",
                )
            }
        }
    }
}
