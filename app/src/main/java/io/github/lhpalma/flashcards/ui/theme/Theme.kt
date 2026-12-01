package io.github.lhpalma.flashcards.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.lhpalma.flashcards.R
import io.github.lhpalma.flashcards.data.ThemeId

/**
 * Estilo LCD. Cada tema é só uma paleta; as telas usam os nomes (page, ink, panel, pt...) e mudam sozinhas
 * quando o tema muda. Os mesmos valores do app web.
 */
@Immutable
data class Lcd(
    val bg: Color, // fundo da página
    val ink: Color, // texto sobre o fundo claro
    val muted: Color, // texto secundário sobre o fundo claro
    val panel: Color, // painéis escuros (LCD invertido)
    val pt: Color, // texto sobre o painel
    val pm: Color, // texto secundário sobre o painel
    val back: Color, // painel retroiluminado (verso da ficha)
)

data class ThemeInfo(val id: ThemeId, val label: String, val lcd: Lcd)

val THEMES = listOf(
    ThemeInfo(ThemeId.AMBER, "ÂMBAR", Lcd(Color(0xFFEBA83F), Color(0xFF2B1A05), Color(0xFF4A2F0A), Color(0xFF1E1204), Color(0xFFFFC15A), Color(0xFFE2A244), Color(0xFFFFD98A))),
    ThemeInfo(ThemeId.SAGE, "SÁLVIA", Lcd(Color(0xFF98AB8A), Color(0xFF1A2118), Color(0xFF232E1F), Color(0xFF10150F), Color(0xFFA9E38B), Color(0xFF8FC47A), Color(0xFFB9E79D))),
    ThemeInfo(ThemeId.BLUE, "AZUL", Lcd(Color(0xFF8FB7D9), Color(0xFF0A1A2C), Color(0xFF16324F), Color(0xFF07111D), Color(0xFF7FD4FF), Color(0xFF5FB0E0), Color(0xFFC4E6FB))),
    ThemeInfo(ThemeId.WINE, "VINHO", Lcd(Color(0xFFD8CCB2), Color(0xFF2A1513), Color(0xFF4A2C28), Color(0xFF2A1213), Color(0xFFEADCC0), Color(0xFFC9B898), Color(0xFFEFE3C8))),
)

fun lcdFor(id: ThemeId): Lcd = (THEMES.find { it.id == id } ?: THEMES[0]).lcd

/** Teclas de resposta: cores de LCDs antigos, iguais em todos os temas. */
object GradeColors {
    private val fg = listOf(Color(0xFFFF6B5E), Color(0xFFFFB02E), Color(0xFF7DFF6B), Color(0xFF6FD3FF))
    private val bg = listOf(Color(0xFF1C0A08), Color(0xFF1C1205), Color(0xFF0B1A0B), Color(0xFF07141F))
    fun fg(grade: Int) = fg[grade - 1]
    fun bg(grade: Int) = bg[grade - 1]
}

val LocalLcd = staticCompositionLocalOf { THEMES[0].lcd }

object Fonts {
    @OptIn(ExperimentalTextApi::class)
    val head = FontFamily(
        Font(R.font.doto, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800))),
    )
    val lcd = FontFamily(Font(R.font.vt323))
    val mono = FontFamily(Font(R.font.share_tech_mono))
}

/** Atalhos de estilo de texto. Os tamanhos seguem os px do app web (1 px de CSS ≈ 1 sp). */
object Type {
    fun mono(size: TextUnit = 15.sp, spacing: TextUnit = 0.em) = TextStyle(fontFamily = Fonts.mono, fontSize = size, letterSpacing = spacing, lineHeight = size * 1.4)
    fun lcd(size: TextUnit) = TextStyle(fontFamily = Fonts.lcd, fontSize = size, lineHeight = size * 1.05)
    fun head(size: TextUnit) = TextStyle(fontFamily = Fonts.head, fontWeight = FontWeight.ExtraBold, fontSize = size, lineHeight = size * 1.05, letterSpacing = 0.02.em)
}

@Composable
fun FlashcardsTheme(theme: ThemeId, content: @Composable () -> Unit) {
    val lcd = lcdFor(theme)
    // O Material só aparece em detalhes (menus, seleção de texto); as cores vêm do tema LCD.
    val scheme = darkColorScheme(
        primary = lcd.pt,
        onPrimary = lcd.panel,
        surface = lcd.panel,
        onSurface = lcd.pt,
        surfaceContainer = lcd.panel,
        background = lcd.bg,
        onBackground = lcd.ink,
    )
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalLcd provides lcd, content = content)
    }
}
