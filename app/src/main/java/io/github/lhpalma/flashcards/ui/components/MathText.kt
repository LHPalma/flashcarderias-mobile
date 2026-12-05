package io.github.lhpalma.flashcards.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.view.MotionEvent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.lhpalma.flashcards.core.MathStyle
import io.github.lhpalma.flashcards.core.hasMath
import io.github.lhpalma.flashcards.core.mathHtml
import io.github.lhpalma.flashcards.ui.theme.Fonts

/**
 * Texto da ficha com fórmulas LaTeX desenhadas pelo KaTeX (embutido no app, funciona sem internet). Sem fórmula, é
 * um Text comum. [parts] são trechos com destaque (as lacunas): [markBg] de fundo e [markFg] na letra. Com
 * [maskIsText], o trecho destacado é a dica de uma lacuna escondida, e não uma fórmula.
 */
@Composable
fun MathText(
    parts: List<Pair<String, Boolean>>,
    style: TextStyle,
    modifier: Modifier = Modifier,
    markBg: Color = Color.Unspecified,
    markFg: Color = Color.Unspecified,
    maskIsText: Boolean = false,
) {
    val color = LocalContentColor.current
    val plain = remember(parts) { parts.joinToString("") { it.first } }
    if (!hasMath(plain)) {
        val text = buildAnnotatedString {
            for ((t, mark) in parts) {
                if (mark) withStyle(SpanStyle(background = markBg, color = markFg)) { append(t) } else append(t)
            }
        }
        Text(text, style = style, modifier = modifier)
        return
    }
    val density = LocalDensity.current
    val size = style.fontSize.value * density.fontScale
    val lineHeight = if (style.lineHeight.isSp && style.fontSize.isSp) style.lineHeight.value / style.fontSize.value else 1.2f
    val css = MathStyle(
        color = color.css(),
        markBg = markBg.takeOrElse(color).css(),
        markFg = markFg.takeOrElse(Color.White).css(),
        sizePx = size,
        lineHeight = lineHeight,
        font = if (style.fontFamily == Fonts.lcd) "vt323" else "share_tech_mono",
    )
    val html = remember(parts, css, maskIsText) { mathHtml(parts, css, maskIsText) }
    // Altura medida pela página depois de desenhar; até lá, a vista fica invisível com uma altura provisória.
    var height by remember(html) { mutableStateOf<Int?>(null) }
    AndroidView(
        factory = { LcdWebView(it, KATEX_BASE_URL) },
        update = { v ->
            v.onHeight = { height = it }
            v.show(html)
        },
        onRelease = { it.destroy() },
        modifier = modifier
            .fillMaxWidth()
            .height((height ?: (size * lineHeight * 2).toInt()).dp)
            .alpha(if (height == null) 0f else 1f)
            .semantics { contentDescription = plain },
    )
}

private fun Color.takeOrElse(other: Color) = if (this == Color.Unspecified) other else this

internal fun Color.css() = "rgba(${(red * 255).toInt()}, ${(green * 255).toInt()}, ${(blue * 255).toInt()}, $alpha)"

private const val KATEX_BASE_URL = "file:///android_asset/katex/"

/**
 * WebView só para mostrar: não navega e não carrega nada da rede nem de arquivos fora dos recursos do app ([baseUrl]
 * é uma pasta de assets). Sem [interactive], também não recebe toques: o toque passa para a ficha, que vira, e o
 * arrastar rola a tela. Com [interactive] (tela cheia), aceita pinça para ampliar e arrastar.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
internal class LcdWebView(context: Context, private val baseUrl: String, private val interactive: Boolean = false) : WebView(context) {
    var onHeight: (Int) -> Unit = {}
    private var shown: String? = null

    init {
        setBackgroundColor(AndroidColor.TRANSPARENT)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS // o texto vai na semântica do Compose
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false // não afeta file:///android_asset
        settings.allowContentAccess = false
        settings.blockNetworkLoads = true
        settings.textZoom = 100 // o tamanho já vem com a escala de fonte do sistema
        if (interactive) {
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
        }
        addJavascriptInterface(Bridge(), "Lcd")
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
        }
    }

    fun show(html: String) {
        if (html == shown) return
        shown = html
        loadDataWithBaseURL(baseUrl, html, "text/html", "utf-8", null)
    }

    private inner class Bridge {
        @JavascriptInterface
        fun height(px: Int) {
            post { if (px > 0) onHeight(px) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) = interactive && super.onTouchEvent(event)

    override fun dispatchTouchEvent(event: MotionEvent) = interactive && super.dispatchTouchEvent(event)
}
