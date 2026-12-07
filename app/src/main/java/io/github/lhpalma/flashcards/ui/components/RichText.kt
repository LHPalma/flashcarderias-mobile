package io.github.lhpalma.flashcards.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.lhpalma.flashcards.core.Block
import io.github.lhpalma.flashcards.core.blocks
import io.github.lhpalma.flashcards.data.MediaStore
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import io.github.lhpalma.flashcards.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Conteúdo da ficha: texto, fórmulas (KaTeX), imagens (`![texto alternativo](arquivo)`) e diagramas (blocos
 * ` ```dot `). Sem imagem nem diagrama, é o [MathText]; com eles, cada um ocupa a linha dele, entre os trechos de
 * texto. Os parâmetros são os do [MathText]; [imageHeight] é a altura máxima de imagens e diagramas.
 */
@Composable
fun RichText(
    parts: List<Pair<String, Boolean>>,
    style: TextStyle,
    modifier: Modifier = Modifier,
    markBg: Color = Color.Unspecified,
    markFg: Color = Color.Unspecified,
    maskIsText: Boolean = false,
    imageHeight: Dp = 240.dp,
) {
    val bs = remember(parts) { blocks(parts) }
    if (bs.size == 1 && bs[0] is Block.Text) return MathText(parts, style, modifier, markBg, markFg, maskIsText)
    val mark = if (markBg == Color.Unspecified) LocalContentColor.current else markBg
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (b in bs) when (b) {
            is Block.Text -> MathText(b.parts, style, Modifier, markBg, markFg, maskIsText)
            is Block.Image -> CardImage(b.file, b.alt, if (b.marked) mark else null, imageHeight)
            is Block.Diagram -> CardDiagram(b.kind, b.source, if (b.marked) mark else null, imageHeight)
        }
    }
}

@Composable
fun RichText(text: String, style: TextStyle, modifier: Modifier = Modifier, imageHeight: Dp = 240.dp) =
    RichText(listOf(text to false), style, modifier, imageHeight = imageHeight)

internal sealed interface Loaded {
    data object Loading : Loaded
    data object Missing : Loaded
    data class Ready(val bitmap: ImageBitmap) : Loaded
}

/** Lê a imagem da pasta do app fora da linha principal, reduzida para [side] px no lado maior. */
@Composable
internal fun loadImage(file: String, side: Int): Loaded {
    val context = LocalContext.current
    val loaded by produceState<Loaded>(Loaded.Loading, file, side) {
        value = withContext(Dispatchers.IO) {
            MediaStore(context).file(file)?.let { f -> runCatching { MediaStore.decode(f, side) }.getOrNull() }
                ?.let { Loaded.Ready(it.asImageBitmap()) } ?: Loaded.Missing
        }
    }
    return loaded
}

/**
 * Imagem da ficha, na largura dela e com altura até [maxHeight]. O botão de lupa abre a imagem em tela cheia, com
 * zoom; ele é separado da imagem porque tocar na ficha vira a ficha. [border]: destaque (a resposta de uma lacuna).
 */
@Composable
fun CardImage(file: String, alt: String, border: Color?, maxHeight: Dp = 240.dp) {
    val color = LocalContentColor.current
    val shape = RoundedCornerShape(8.dp)
    var zoom by remember { mutableStateOf(false) }
    when (val img = loadImage(file, PREVIEW_SIDE)) {
        Loaded.Loading -> Box(Modifier.fillMaxWidth().heightIn(min = 48.dp))
        Loaded.Missing -> Text(
            if (alt.isEmpty()) "[imagem não encontrada]" else "[imagem não encontrada: $alt]",
            style = Type.mono(13.sp),
            color = color.copy(alpha = 0.7f),
        )
        // A moldura tem a proporção da imagem (larga até a ficha, alta até maxHeight), para a lupa ficar sobre ela.
        is Loaded.Ready -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .heightIn(max = maxHeight)
                    .aspectRatio(img.bitmap.width.toFloat() / img.bitmap.height.coerceAtLeast(1)),
            ) {
                Image(
                    img.bitmap,
                    contentDescription = alt.ifEmpty { "Imagem" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shape)
                        .then(if (border != null) Modifier.border(3.dp, border, shape).padding(3.dp) else Modifier),
                )
                ZoomButton("Ampliar imagem", Modifier.align(Alignment.BottomEnd)) { zoom = true }
            }
        }
    }
    if (zoom) ImageViewer(file, alt, onClose = { zoom = false })
}

/** Botão de lupa no canto da imagem ou do diagrama: abre em tela cheia. */
@Composable
internal fun ZoomButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .padding(6.dp)
            .size(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text("⤢", style = Type.mono(20.sp), color = Color.White)
    }
}

/**
 * Imagem em tela cheia: pinça para ampliar, arrastar para mover, toque duplo para voltar ao tamanho inicial.
 * [overlay] desenha por cima da imagem, no tamanho dela (as regiões da oclusão, por exemplo).
 */
@Composable
fun ImageViewer(file: String, alt: String, overlay: (DrawScope.() -> Unit)? = null, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 6f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { scale = 1f; offset = Offset.Zero })
                },
        ) {
            val img = loadImage(file, MediaStore.MAX_SIDE)
            if (img is Loaded.Ready) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .aspectRatio(img.bitmap.width.toFloat() / img.bitmap.height.coerceAtLeast(1))
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                ) {
                    Image(img.bitmap, contentDescription = alt.ifEmpty { "Imagem" }, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    if (overlay != null) Canvas(Modifier.fillMaxSize(), onDraw = overlay)
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (alt.isNotEmpty()) Text(alt, style = Type.mono(14.sp), color = Color.White)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("PINÇA PARA AMPLIAR", style = Type.mono(11.sp, 0.14.em), color = Color.White.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
                    Text(
                        "✕ FECHAR",
                        style = Type.mono(14.sp, 0.1.em),
                        color = LocalLcd.current.pt,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = onClose)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

private const val PREVIEW_SIDE = 1200
