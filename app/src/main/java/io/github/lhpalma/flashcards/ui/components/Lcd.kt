package io.github.lhpalma.flashcards.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import io.github.lhpalma.flashcards.ui.theme.Type
import java.util.Locale

private val PT = Locale.forLanguageTag("pt-BR")
fun String.up(): String = uppercase(PT)

/* ---------- fundo com trama de pontos ---------- */

/** Fundo da página: a cor do tema com uma trama de pontos, como a tela de um LCD. */
@Composable
fun Modifier.dotBackground(): Modifier {
    val lcd = LocalLcd.current
    val density = LocalDensity.current
    val brush = remember(lcd, density) {
        val step = with(density) { 12.dp.toPx() }.toInt().coerceAtLeast(4)
        val radius = with(density) { 1.5.dp.toPx() }
        val tile = ImageBitmap(step, step)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, GraphicsCanvas(tile), Size(step.toFloat(), step.toFloat())) {
            // 14%: com mais que isso, o texto secundário perde contraste quando cai sobre um ponto da trama
            drawCircle(lcd.ink.copy(alpha = 0.14f), radius, Offset(step / 2f, step / 2f))
        }
        ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    }
    return this.background(lcd.bg).background(brush)
}

/* ---------- ícones (os mesmos desenhos do app web) ---------- */

object LcdIcons {
    private fun build(name: String, block: ImageVector.Builder.() -> Unit) =
        ImageVector.Builder(name, 20.dp, 20.dp, 24f, 24f).apply(block).build()

    private fun ImageVector.Builder.stroke(d: String) =
        addPath(addPathNodes(d), stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Square)

    private fun ImageVector.Builder.fill(d: String, alpha: Float = 1f) =
        addPath(addPathNodes(d), fill = SolidColor(Color.Black), fillAlpha = alpha)

    val Back = build("back") { stroke("M19 12H5M11 6l-6 6 6 6") }
    val Close = build("close") { stroke("M6 6l12 12M18 6L6 18") }
    val Sliders = build("sliders") {
        stroke("M4 7h10M18 7h2M4 17h2M10 17h10")
        stroke("M14 5h4v4h-4z")
        stroke("M6 15h4v4h-4z")
    }
    val More = build("more") {
        fill("M4 10.5h3v3h-3z")
        fill("M10.5 10.5h3v3h-3z")
        fill("M17 10.5h3v3h-3z")
    }
    val Grid = build("grid") {
        val ops = listOf(1f, .5f, 1f, .5f, 1f, .5f, 1f, 1f, .5f)
        ops.forEachIndexed { i, o ->
            val x = 3 + (i % 3) * 7
            val y = 3 + (i / 3) * 7
            fill("M$x ${y}h4v4h-4z", o)
        }
    }
}

/* ---------- teclas ---------- */

enum class KeyVariant { SOLID, OUTLINE, BAR, LIT, LIT_OUTLINE }

private val KeyShape = RoundedCornerShape(10.dp)

/** Tecla (botão). As variantes LIT são para usar dentro de um painel escuro. */
@Composable
fun Key(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: KeyVariant = KeyVariant.SOLID,
    compact: Boolean = false,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    val lcd = LocalLcd.current
    val (border, bg, fg) = when (variant) {
        KeyVariant.SOLID -> Triple(lcd.panel, lcd.panel, lcd.pt)
        KeyVariant.OUTLINE -> Triple(lcd.panel, Color.Transparent, lcd.ink)
        KeyVariant.BAR -> Triple(lcd.ink, lcd.ink, lcd.bg)
        KeyVariant.LIT -> Triple(lcd.pt, lcd.pt, lcd.panel)
        KeyVariant.LIT_OUTLINE -> Triple(lcd.pt, Color.Transparent, lcd.pt)
    }
    val bar = variant == KeyVariant.BAR
    val style = when {
        bar -> Type.mono(16.sp, 0.14.em)
        compact -> Type.mono(14.sp, 0.06.em)
        else -> Type.mono(15.sp, 0.1.em)
    }
    Box(
        modifier = modifier
            .then(if (bar) Modifier.fillMaxWidth() else Modifier)
            .heightIn(min = if (bar) 52.dp else 44.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(KeyShape)
            .background(bg)
            .border(2.dp, border, KeyShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)
            .padding(horizontal = if (compact) 8.dp else 16.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text.up(), style = style, color = fg, textAlign = TextAlign.Center)
    }
}

/** Tecla quadrada só com ícone, no cabeçalho. [outline] para usar sobre o fundo claro. */
@Composable
fun IconKey(icon: ImageVector, label: String, onClick: () -> Unit, outline: Boolean = false) {
    val lcd = LocalLcd.current
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(KeyShape)
            .then(if (outline) Modifier.border(2.dp, lcd.panel, KeyShape) else Modifier.background(lcd.panel))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (outline) lcd.ink else lcd.pt)
    }
}

/* ---------- painéis e rótulos ---------- */

/** Painel escuro (display invertido). */
@Composable
fun Panel(modifier: Modifier = Modifier, gap: Dp = 10.dp, content: @Composable ColumnScope.() -> Unit) {
    val lcd = LocalLcd.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(lcd.panel)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        CompositionLocalProvider(LocalContentColor provides lcd.pt) { content() }
    }
}

/** Caixa de contorno sobre o fundo claro, com fundo sólido para o texto ler bem. */
@Composable
fun OutlineBox(modifier: Modifier = Modifier, gap: Dp = 2.dp, content: @Composable ColumnScope.() -> Unit) {
    val lcd = LocalLcd.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(lcd.bg)
            .border(2.dp, lcd.panel, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        CompositionLocalProvider(LocalContentColor provides lcd.ink) { content() }
    }
}

/** Rótulo pequeno em caixa-alta. [onPanel] para usar sobre o painel escuro. */
@Composable
fun Label(text: String, modifier: Modifier = Modifier, onPanel: Boolean = false, heading: Boolean = false, color: Color? = null) {
    val lcd = LocalLcd.current
    Text(
        text.up(),
        modifier = if (heading) modifier.semantics { heading() } else modifier,
        style = Type.mono(11.sp, 0.16.em),
        color = color ?: if (onPanel) lcd.pm else lcd.muted,
    )
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) {
    Text(text, modifier = modifier, style = Type.mono(13.sp), color = LocalLcd.current.muted, textAlign = align)
}

@Composable
fun FieldLabel(text: String) {
    Text(text.up(), style = Type.mono(12.sp, 0.16.em), color = LocalLcd.current.muted)
}

/** Número estilo LCD: os dígitos acesos sobre "8" apagados ao fundo. */
@Composable
fun Seg(value: Any, digits: Int = 2, size: TextUnit = 50.sp, onPanel: Boolean = false, modifier: Modifier = Modifier) {
    val lcd = LocalLcd.current
    val text = if (value is Int) value.toString().padStart(digits, '0') else value.toString()
    val ghost = if (onPanel) lcd.pt.copy(alpha = 0.13f) else lcd.ink.copy(alpha = 0.16f)
    val style = Type.lcd(size).copy(lineHeight = size)
    Box(modifier.clearAndSetSemantics { contentDescription = text }) {
        Text("8".repeat(maxOf(digits, text.length)), style = style, color = ghost)
        Text(text, style = style)
    }
}

/** Barra de 10 segmentos (progresso, meta). */
@Composable
fun SegBar(
    lit: Int,
    on: Color,
    off: Color,
    modifier: Modifier = Modifier,
    height: Dp = 10.dp,
    count: Int = 10,
    partial: Int = 0, // segmentos depois dos acesos, até este, em [partialColor] (progresso parcial)
    partialColor: Color = on,
) {
    Row(modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(count) { i ->
            Box(Modifier.weight(1f).height(height).background(if (i < lit) on else if (i < partial) partialColor else off))
        }
    }
}

/** Filtro em forma de etiqueta (tags do deck). */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val lcd = LocalLcd.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .background(if (selected) lcd.panel else Color.Transparent)
            .border(2.dp, lcd.panel, shape)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text.up(), style = Type.mono(12.sp, 0.06.em), color = if (selected) lcd.pt else lcd.ink)
    }
}

/** Botão de escolha (tema, modo): fica aceso quando escolhido. */
@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) {
    val lcd = LocalLcd.current
    Row(
        modifier
            .heightIn(min = 52.dp)
            .clip(KeyShape)
            .background(if (selected) lcd.panel else Color.Transparent)
            .border(2.dp, lcd.panel, KeyShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, if (leading == null) Alignment.CenterHorizontally else Alignment.Start),
    ) {
        leading?.invoke()
        Text(text.up(), style = Type.mono(14.sp, 0.08.em), color = if (selected) lcd.pt else lcd.ink)
    }
}

/* ---------- página ---------- */

/**
 * Moldura das telas: cabeçalho (rótulo, título, voltar, ações), linha de status, conteúdo e, se houver,
 * uma área fixa no rodapé (por exemplo, "Estudar tudo"). Com [scroll] falso, o conteúdo cuida da própria rolagem.
 */
@Composable
fun Page(
    title: String,
    eyebrow: String = "FLASHCARDS",
    small: Boolean = false,
    onBack: (() -> Unit)? = null,
    status: String = "",
    scroll: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val lcd = LocalLcd.current
    Box(Modifier.fillMaxSize().dotBackground(), contentAlignment = Alignment.TopCenter) {
        CompositionLocalProvider(LocalContentColor provides lcd.ink) {
            BoxWithConstraints(
                Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                val wide = maxWidth > 420.dp
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 20.dp, bottom = 16.dp)) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (onBack != null) IconKey(LcdIcons.Back, "Voltar", onBack)
                        Column(Modifier.weight(1f)) {
                            Text(eyebrow.up(), style = Type.mono(12.sp, 0.16.em), color = lcd.muted, modifier = Modifier.padding(bottom = 4.dp))
                            Text(
                                title.up() + if (small) "" else "_",
                                style = Type.head(if (small) 24.sp else if (wide) 34.sp else 30.sp),
                                modifier = Modifier.semantics { heading() },
                            )
                        }
                        actions()
                    }
                    if (status.isNotEmpty()) {
                        Text(
                            status,
                            style = Type.mono(13.sp),
                            color = lcd.muted,
                            modifier = Modifier.padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    val body = Modifier.weight(1f).fillMaxWidth()
                    Column(
                        if (scroll) body.verticalScroll(rememberScrollState()) else body,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        content()
                        if (scroll) Spacer(Modifier.height(2.dp))
                    }
                    if (bottom != null) {
                        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = bottom)
                    }
                }
            }
        }
    }
}

/** Texto de "vazio" ou "carregando", centralizado. */
@Composable
fun EmptyText(text: String) {
    Text(
        text.up(),
        style = Type.mono(15.sp),
        color = LocalLcd.current.muted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
    )
}
