package io.github.lhpalma.flashcards.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.lhpalma.flashcards.core.Occlusion
import io.github.lhpalma.flashcards.core.OcclusionMask
import io.github.lhpalma.flashcards.core.imageMarkdown
import io.github.lhpalma.flashcards.data.MediaStore
import io.github.lhpalma.flashcards.data.ThemeId
import io.github.lhpalma.flashcards.ui.components.OcclusionImage
import io.github.lhpalma.flashcards.ui.screens.OcclusionEditor
import io.github.lhpalma.flashcards.ui.theme.FlashcardsTheme
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Editor e ficha da oclusão de imagem: arrastar cria a região, e a ficha esconde e revela. Salva prints. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h860dp-xxhdpi")
class OcclusionUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** Um "mapa" com três círculos e rótulos, guardado na pasta de imagens. */
    private fun picture(): String {
        val b = Bitmap.createBitmap(800, 500, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2B6CB0.toInt() }
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 44f }
        for ((i, x) in listOf(160f, 400f, 640f).withIndex()) {
            c.drawCircle(x, 200f, 90f, p)
            c.drawText(listOf("Norte", "Centro", "Sul")[i], x - 70f, 380f, t)
        }
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        return MediaStore(ctx).add(ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())!!
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File("build/screenshots").apply { mkdirs() }.let { File(it, "$name.png").outputStream().use { o -> bmp.compress(Bitmap.CompressFormat.PNG, 100, o) } }
    }

    @Test fun drawMasksThenStudy() {
        val file = picture()
        var occ by mutableStateOf(Occlusion(listOf(OcclusionMask(1, 0.05f, 0.7f, 0.35f, 0.85f, "Norte"))))
        rule.setContent {
            FlashcardsTheme(ThemeId.AMBER) {
                val lcd = LocalLcd.current
                CompositionLocalProvider(LocalContentColor provides lcd.ink) {
                    Column(Modifier.background(lcd.bg).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OcclusionEditor(imageMarkdown(file, "mapa"), occ, { occ = it }, onPickImage = {})
                    }
                }
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("mapa, 1 regiões escondidas").fetchSemanticsNodes().isNotEmpty() }
        // Arrasta sobre o rótulo "Centro": região nova, ficha 2, já escolhida.
        rule.onAllNodesWithContentDescription("mapa, 1 regiões escondidas")[0].performTouchInput {
            down(Offset(width * 0.38f, height * 0.7f))
            moveTo(Offset(width * 0.5f, height * 0.78f))
            moveTo(Offset(width * 0.64f, height * 0.85f))
            up()
        }
        rule.waitForIdle()
        assertEquals(2, occ.masks.size)
        assertEquals(2, occ.masks[1].n)
        assertTrue(occ.masks[1].left in 0.36f..0.40f && occ.masks[1].right in 0.62f..0.66f)
        rule.onNodeWithText("REGIÃO ESCOLHIDA · FICHA 2").assertExists()
        // Um toque só (sem arrastar) não cria região.
        rule.onAllNodesWithContentDescription("mapa, 2 regiões escondidas")[0].performTouchInput { click(Offset(width * 0.9f, height * 0.1f)) }
        rule.waitForIdle()
        assertEquals(2, occ.masks.size)
        shot("17-occlusion-editor")
    }

    @Test fun cardHidesAndReveals() {
        val file = picture()
        val occ = Occlusion(
            listOf(
                OcclusionMask(1, 0.05f, 0.7f, 0.35f, 0.85f, "Norte"),
                OcclusionMask(2, 0.36f, 0.7f, 0.64f, 0.85f, "Centro"),
                OcclusionMask(3, 0.66f, 0.7f, 0.95f, 0.85f, "Sul"),
            ),
        )
        rule.setContent {
            FlashcardsTheme(ThemeId.AMBER) {
                val lcd = LocalLcd.current
                Column(Modifier.background(lcd.bg).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    CompositionLocalProvider(LocalContentColor provides lcd.pt) {
                        Column(Modifier.background(lcd.panel).padding(12.dp)) { OcclusionImage(file, "mapa", occ, 2, reveal = false) }
                    }
                    CompositionLocalProvider(LocalContentColor provides lcd.panel) {
                        Column(Modifier.background(lcd.back).padding(12.dp)) { OcclusionImage(file, "mapa", occ, 2, reveal = true) }
                    }
                }
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("mapa, região 2 revelada").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithContentDescription("mapa, região 2 escondida").fetchSemanticsNodes().single()
        shot("18-occlusion-card")
    }
}
