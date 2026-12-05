package io.github.lhpalma.flashcards.ui.screens

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.lhpalma.flashcards.core.Crop
import io.github.lhpalma.flashcards.core.drag
import io.github.lhpalma.flashcards.core.handleAt
import io.github.lhpalma.flashcards.data.MediaStore
import io.github.lhpalma.flashcards.ui.components.Hint
import io.github.lhpalma.flashcards.ui.components.Key
import io.github.lhpalma.flashcards.ui.components.KeyVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CropSaver = listSaver<Crop, Float>({ listOf(it.left, it.top, it.right, it.bottom) }, { Crop(it[0], it[1], it[2], it[3]) })

/**
 * Recortar e girar a imagem [file] antes de inserir: arrastar os cantos recorta, arrastar o meio move o recorte, e
 * "Girar" vira 90° no sentido horário. [onDone] recebe o nome da cópia editada (a original fica como está).
 */
@Composable
fun ImageCropper(file: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var turns by rememberSaveable { mutableStateOf(0) }
    var crop by rememberSaveable(stateSaver = CropSaver) { mutableStateOf(Crop()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val base by produceState<Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { MediaStore(context).file(file)?.let { MediaStore.decode(it, 1200) } }
    }
    val shown = remember(base, turns) {
        base?.let { b ->
            if (turns % 4 == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f * (turns % 4)) }, true)
        }?.asImageBitmap()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().heightIn(max = 360.dp), contentAlignment = Alignment.Center) {
            if (shown != null) Box(Modifier.aspectRatio(shown.width.toFloat() / shown.height.coerceAtLeast(1))) {
                Image(shown, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = "Área de recorte: arraste os cantos" }
                        .pointerInput(turns) {
                            val slop = 32.dp.toPx()
                            // O canto é escolhido onde o dedo encostou, e o recorte acompanha o dedo desde o início.
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val p = down.position
                                val handle = crop.handleAt(p.x / size.width, p.y / size.height, slop / size.width, slop / size.height)
                                    ?: return@awaitEachGesture
                                down.consume()
                                drag(down.id) { change ->
                                    val d = change.positionChange()
                                    change.consume()
                                    crop = crop.drag(handle, d.x / size.width, d.y / size.height)
                                }
                            }
                        },
                ) {
                    val l = crop.left * size.width
                    val t = crop.top * size.height
                    val r = crop.right * size.width
                    val b = crop.bottom * size.height
                    val shade = Color.Black.copy(alpha = 0.55f)
                    // Escurece o que fica de fora do recorte.
                    drawRect(shade, Offset.Zero, Size(size.width, t))
                    drawRect(shade, Offset(0f, b), Size(size.width, size.height - b))
                    drawRect(shade, Offset(0f, t), Size(l, b - t))
                    drawRect(shade, Offset(r, t), Size(size.width - r, b - t))
                    drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(2.dp.toPx()))
                    // Terços, para ajudar a enquadrar.
                    for (k in 1..2) {
                        val x = l + (r - l) * k / 3
                        val y = t + (b - t) * k / 3
                        drawLine(Color.White.copy(alpha = 0.4f), Offset(x, t), Offset(x, b), 1.dp.toPx())
                        drawLine(Color.White.copy(alpha = 0.4f), Offset(l, y), Offset(r, y), 1.dp.toPx())
                    }
                    val c = 14.dp.toPx()
                    for ((x, y) in listOf(l to t, r to t, l to b, r to b)) {
                        drawRect(Color.White, Offset(x - c / 2, y - c / 2), Size(c, c))
                    }
                }
            } else Hint("Abrindo a imagem…")
        }
        Hint("Arraste os cantos para recortar e o meio para mover o recorte.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("↻ Girar", { turns = (turns + 1) % 4; crop = crop.rotated() }, Modifier.weight(1f), KeyVariant.OUTLINE, enabled = !busy)
            Key("Imagem toda", { crop = Crop() }, Modifier.weight(1f), KeyVariant.OUTLINE, enabled = !busy && !crop.isFull)
        }
        error?.let { Hint(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key("Voltar", onCancel, Modifier.weight(1f), KeyVariant.OUTLINE, enabled = !busy)
            Key("Aplicar ▮", {
                if (turns == 0 && crop.isFull) return@Key onCancel()
                busy = true
                scope.launch {
                    val name = withContext(Dispatchers.IO) { runCatching { MediaStore(context).edit(file, turns, crop) }.getOrNull() }
                    busy = false
                    if (name == null) error = "Não consegui editar a imagem." else onDone(name)
                }
            }, Modifier.weight(1f), enabled = !busy && shown != null)
        }
    }
}
