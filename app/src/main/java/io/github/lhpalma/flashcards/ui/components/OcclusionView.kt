package io.github.lhpalma.flashcards.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lhpalma.flashcards.core.Occlusion
import io.github.lhpalma.flashcards.ui.theme.Type

/** Cores das regiões: [target] é a da vez (destaque), [other] as outras escondidas. */
data class OcclusionColors(val target: Color, val other: Color = Color(0xFF7D7D7D))

/**
 * Desenha as regiões sobre a imagem (que ocupa toda a área). Com [target], é uma ficha: na frente ([reveal] falso) a
 * região da vez fica coberta com "?"; no verso ela aparece, só contornada. As outras ficam cobertas se
 * [Occlusion.hideAll]. Sem [target] (editor), todas aparecem translúcidas e numeradas, e [selected] fica contornada.
 */
fun DrawScope.drawOcclusion(
    occlusion: Occlusion,
    target: Int?,
    reveal: Boolean,
    colors: OcclusionColors,
    text: TextMeasurer,
    selected: Int = -1,
) {
    val stroke = 3.dp.toPx()
    occlusion.masks.forEachIndexed { i, m ->
        val topLeft = Offset(m.left * size.width, m.top * size.height)
        val box = Size((m.right - m.left) * size.width, (m.bottom - m.top) * size.height)
        fun label(s: String, on: Color) {
            val style = Type.mono(14.sp).copy(color = if (on.luminance() > 0.5f) Color.Black else Color.White)
            val laid = text.measure(s, style)
            if (laid.size.width <= box.width && laid.size.height <= box.height) {
                drawText(laid, topLeft = topLeft + Offset((box.width - laid.size.width) / 2, (box.height - laid.size.height) / 2))
            }
        }
        when {
            target == null -> {
                drawRect(colors.target.copy(alpha = 0.55f), topLeft, box)
                drawRect(if (i == selected) colors.target else colors.target.copy(alpha = 0.8f), topLeft, box, style = Stroke(if (i == selected) stroke * 1.6f else stroke / 2))
                label(m.n.toString(), colors.target)
            }
            m.n == target && reveal -> drawRect(colors.target, topLeft, box, style = Stroke(stroke))
            m.n == target -> {
                drawRect(colors.target, topLeft, box)
                label("?", colors.target)
            }
            occlusion.hideAll -> drawRect(colors.other, topLeft, box)
        }
    }
}

/**
 * Imagem da oclusão numa ficha, com as regiões desenhadas por [drawOcclusion], na largura da ficha e com altura até
 * [maxHeight]. A lupa abre em tela cheia, com as mesmas regiões. [content] vai por cima (o editor põe os gestos).
 */
@Composable
fun OcclusionImage(
    file: String,
    alt: String,
    occlusion: Occlusion,
    target: Int?,
    reveal: Boolean,
    maxHeight: Dp = 320.dp,
    selected: Int = -1,
    zoomable: Boolean = true,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val colors = OcclusionColors(LocalContentColor.current)
    val text = rememberTextMeasurer()
    var zoom by remember { mutableStateOf(false) }
    val draw: DrawScope.() -> Unit = { drawOcclusion(occlusion, target, reveal, colors, text, selected) }
    when (val img = loadImage(file, 1200)) {
        Loaded.Loading -> Box(Modifier.fillMaxWidth().heightIn(min = 48.dp))
        Loaded.Missing -> Text(
            if (alt.isEmpty()) "[imagem não encontrada]" else "[imagem não encontrada: $alt]",
            style = Type.mono(13.sp),
            color = LocalContentColor.current.copy(alpha = 0.7f),
        )
        is Loaded.Ready -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.heightIn(max = maxHeight).aspectRatio(img.bitmap.width.toFloat() / img.bitmap.height.coerceAtLeast(1))) {
                Image(
                    img.bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .semantics {
                            contentDescription = alt.ifEmpty { "Imagem" } + when {
                                target == null -> ", ${occlusion.masks.size} regiões escondidas"
                                reveal -> ", região $target revelada"
                                else -> ", região $target escondida"
                            }
                        },
                    onDraw = draw,
                )
                content()
                if (zoomable) ZoomButton("Ampliar imagem", Modifier.align(Alignment.BottomEnd)) { zoom = true }
            }
        }
    }
    if (zoom) ImageViewer(file, alt, overlay = draw, onClose = { zoom = false })
}
