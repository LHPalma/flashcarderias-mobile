package io.github.lhpalma.flashcards.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.test.core.app.ApplicationProvider
import io.github.lhpalma.flashcards.data.MediaStore
import io.github.lhpalma.flashcards.data.ThemeId
import io.github.lhpalma.flashcards.ui.screens.ImageCropper
import io.github.lhpalma.flashcards.ui.theme.FlashcardsTheme
import io.github.lhpalma.flashcards.ui.theme.LocalLcd
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A tela de recortar e girar: arrastar um canto, girar e aplicar gera a cópia certa. Salva um print. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h860dp-xxhdpi")
class CropperTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun dragRotateAndApply() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        // 600×300: metade esquerda vermelha, direita azul.
        val b = Bitmap.createBitmap(600, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        for (x in 300 until 600) for (y in 0 until 300) b.setPixel(x, y, Color.BLUE)
        val store = MediaStore(context)
        val name = store.add(ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())!!
        var result: String? = null
        rule.setContent {
            FlashcardsTheme(ThemeId.AMBER) {
                Box(Modifier.background(LocalLcd.current.bg).padding(16.dp)) {
                    ImageCropper(name, onDone = { result = it }, onCancel = {})
                }
            }
        }
        rule.waitUntil(10_000) { runCatching { rule.onNodeWithContentDescription("Área de recorte: arraste os cantos").assertExists() }.isSuccess }
        // Arrasta o canto de cima à esquerda até a metade da largura: sobra só a metade azul.
        rule.onNodeWithContentDescription("Área de recorte: arraste os cantos").performTouchInput {
            down(Offset(2f, 2f))
            moveBy(Offset(20f, 0f))
            moveTo(Offset(width / 2f, 2f))
            up()
        }
        rule.onNodeWithText("↻ GIRAR").performClick()
        rule.waitForIdle()
        File("build/screenshots").apply { mkdirs() }.let { dir ->
            val view = rule.activity.window.decorView
            val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(shot))
            File(dir, "16-image-crop.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        rule.onNodeWithText("APLICAR ▮").performClick()
        rule.waitUntil(10_000) { result != null }
        val out = BitmapFactory.decodeFile(store.file(result!!)!!.path)
        assertNotNull(out)
        // Metade azul (300×300) girada continua 300×300 e azul.
        assertEquals(300f, out.width.toFloat(), 8f)
        assertEquals(300f, out.height.toFloat(), 8f)
        assertEquals(Color.BLUE, out.getPixel(out.width / 2, out.height / 2))
    }
}
