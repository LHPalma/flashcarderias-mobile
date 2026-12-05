package io.github.lhpalma.flashcards.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.lhpalma.flashcards.core.DiagramKind
import io.github.lhpalma.flashcards.core.DiagramStyle
import io.github.lhpalma.flashcards.core.diagramHtml
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import io.github.lhpalma.flashcards.ui.theme.Type

private const val DIAGRAM_BASE_URL = "file:///android_asset/diagram/"

/**
 * Diagrama da ficha, desenhado no aparelho (sem internet) numa WebView que só mostra. Fica na largura da ficha, com
 * altura até [maxHeight]; a lupa abre em tela cheia, com zoom. [border]: destaque (a resposta de uma lacuna).
 */
@Composable
fun CardDiagram(kind: DiagramKind, source: String, border: Color?, maxHeight: Dp = 240.dp) {
    val color = LocalContentColor.current
    val fontScale = LocalDensity.current.fontScale
    var zoom by remember { mutableStateOf(false) }
    val html = remember(kind, source, color, maxHeight, fontScale) {
        diagramHtml(kind, source, DiagramStyle(color.css(), sizePx = 16f * fontScale, maxHeightPx = maxHeight.value.toInt()))
    }
    // Altura medida pela página depois de desenhar; até lá, a vista fica invisível com uma altura provisória.
    var height by remember(html) { mutableStateOf<Int?>(null) }
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .then(if (border != null) Modifier.border(3.dp, border, shape).padding(6.dp) else Modifier),
    ) {
        AndroidView(
            factory = { LcdWebView(it, DIAGRAM_BASE_URL) },
            update = { v ->
                v.onHeight = { height = it }
                v.show(html)
            },
            onRelease = { it.destroy() },
            modifier = Modifier
                .fillMaxWidth()
                .height((height ?: 120).dp)
                .alpha(if (height == null) 0f else 1f)
                .semantics { contentDescription = "Diagrama (${kind.label})" },
        )
        if (height != null) ZoomButton("Ampliar diagrama", Modifier.align(Alignment.BottomEnd)) { zoom = true }
    }
    if (zoom) DiagramViewer(kind, source) { zoom = false }
}

/** Diagrama em tela cheia, no fundo do app: ocupa a tela, e a pinça amplia e move. */
@Composable
fun DiagramViewer(kind: DiagramKind, source: String, onClose: () -> Unit) {
    val lcd = LocalLcd.current
    val fontScale = LocalDensity.current.fontScale
    val html = remember(kind, source, lcd.ink, fontScale) {
        diagramHtml(kind, source, DiagramStyle(lcd.ink.css(), sizePx = 16f * fontScale, fit = true))
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(lcd.bg)) {
            AndroidView(
                factory = { LcdWebView(it, DIAGRAM_BASE_URL, interactive = true) },
                update = { it.show(html) },
                onRelease = { it.destroy() },
                modifier = Modifier.fillMaxSize().semantics { contentDescription = "Diagrama (${kind.label})" },
            )
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("PINÇA PARA AMPLIAR", style = Type.mono(11.sp, 0.14.em), color = Color.White.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
                    Text(
                        "✕ FECHAR",
                        style = Type.mono(14.sp, 0.1.em),
                        color = lcd.pt,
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
