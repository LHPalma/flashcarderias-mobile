package io.github.lhpalma.flashcards.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.lhpalma.flashcards.FlashcardsApp
import io.github.lhpalma.flashcards.core.addDays
import io.github.lhpalma.flashcards.data.ThemeId
import io.github.lhpalma.flashcards.ui.screens.ProofScreen
import io.github.lhpalma.flashcards.ui.screens.ProofsScreen
import io.github.lhpalma.flashcards.ui.theme.FlashcardsTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Percorre uma demonstração como uma pessoa faria (errando uma vez) e salva prints. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h860dp-xxhdpi")
class ProofUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val source = """
        Mostre que Var(aX+b) = a² Var(X)

        # Quanto vale E(aX+b)?
        + aμ + b
        - a²μ + b
        - aμ
        ? A constante que multiplica sai da esperança sem quadrado.

        # Qual é o desvio?
        + a(X − μ)
        - X − μ
        - a(X − μ) + b
    """.trimIndent()

    private fun shot(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitText(text: String) = rule.waitUntil(10_000) {
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun setUp(): Pair<FlashcardsApp, Pair<Long, Long>> {
        val app = ApplicationProvider.getApplicationContext<FlashcardsApp>()
        val ids = runBlocking {
            val deck = app.repo.createDeck("Probabilidade")
            deck to app.repo.saveProof(deck, null, source)
        }
        return app to ids
    }

    @Test fun `erra, ve o porque, continua e termina`() {
        val (app, ids) = setUp()
        rule.setContent { FlashcardsTheme(ThemeId.AMBER) { ProofScreen(ids.second, onBack = {}) } }
        waitText("Quanto vale")
        rule.onNodeWithText("a²μ + b").performClick()
        waitText("sem quadrado")
        shot("demonstracao-errou")
        rule.onNodeWithText("aμ + b").performClick()
        waitText("Qual é o desvio?")
        shot("demonstracao-passagem-2")
        rule.onNodeWithText("a(X − μ)").performClick()
        waitText("1 de 2 de primeira")
        waitText("Próxima revisão em 1 d")
        shot("demonstracao-completa")
        assertEquals("0", runBlocking { app.db.dao().proof(ids.second) }!!.lastMissed)
    }

    @Test fun `a lista mostra onde parou`() {
        val (app, ids) = setUp()
        runBlocking { app.repo.answerProof(ids.second, run = 0, step = 0, correct = true) }
        rule.setContent { FlashcardsTheme(ThemeId.AMBER) { ProofsScreen(ids.first, onBack = {}, open = {}) } }
        waitText("PAROU NA PASSAGEM 2 DE 2")
        shot("demonstracao-lista")
    }

    @Test fun `a lista mostra quando revisar`() {
        val (app, ids) = setUp()
        runBlocking {
            val fourDaysAgo = addDays(System.currentTimeMillis(), -4)
            app.repo.answerProof(ids.second, run = 0, step = 0, correct = true, now = fourDaysAgo)
            app.repo.answerProof(ids.second, run = 0, step = 1, correct = true, now = fourDaysAgo)
        }
        rule.setContent { FlashcardsTheme(ThemeId.AMBER) { ProofsScreen(ids.first, onBack = {}, open = {}) } }
        waitText("REVISAR HOJE")
        shot("demonstracao-revisar")
    }
}
