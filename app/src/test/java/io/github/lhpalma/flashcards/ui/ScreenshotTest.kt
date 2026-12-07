package io.github.lhpalma.flashcards.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import io.github.lhpalma.flashcards.AppNav
import io.github.lhpalma.flashcards.FlashcardsApp
import io.github.lhpalma.flashcards.core.CardState
import io.github.lhpalma.flashcards.core.DAY_MS
import io.github.lhpalma.flashcards.core.ParsedCard
import io.github.lhpalma.flashcards.core.addDays
import io.github.lhpalma.flashcards.data.ReviewLog
import io.github.lhpalma.flashcards.data.Settings
import io.github.lhpalma.flashcards.data.ThemeId
import io.github.lhpalma.flashcards.ui.theme.FlashcardsTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Percorre o app com dados de exemplo, como uma pessoa faria, e salva uma imagem de cada tela em
 * `app/build/screenshots/`. Serve de teste de fumaça (navegar, estudar, responder) e para conferir o visual
 * sem precisar de um celular ou emulador.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h860dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val out = File("build/screenshots").apply { mkdirs() }

    /** Desenha todas as janelas abertas (a tela e, se houver, um diálogo por cima) numa imagem. */
    private fun shot(name: String) {
        rule.waitForIdle()
        @Suppress("UNCHECKED_CAST")
        val views = Class.forName("android.view.WindowManagerGlobal").let { c ->
            val global = c.getMethod("getInstance").invoke(null)
            (c.getDeclaredField("mViews").apply { isAccessible = true }.get(global) as List<View>).filter { it.isShown }
        }
        val main = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(main.width, main.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        main.draw(canvas)
        for (v in views) {
            if (v === main) continue
            canvas.drawColor(0x99000000.toInt()) // escurecimento atrás do diálogo
            canvas.save()
            canvas.translate((main.width - v.width) / 2f, (main.height - v.height) / 2f)
            v.draw(canvas)
            canvas.restore()
        }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitText(text: String) = rule.waitUntil(10_000) {
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitDesc(text: String) = rule.waitUntil(10_000) {
        rule.onAllNodesWithContentDescription(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun seed(app: FlashcardsApp) = runBlocking {
        val repo = app.repo
        val dao = app.db.dao()
        // Fichas novas na ordem do deck, para as capturas não mudarem de um dia para o outro.
        repo.saveSettings(Settings(newPerDay = 10, dailyGoal = 30, newOrder = io.github.lhpalma.flashcards.core.NewOrder.ADDED))
        val words = listOf(
            "the bread" to "o pão", "to wonder" to "perguntar-se", "although" to "embora", "the drawer" to "a gaveta",
            "to borrow" to "pegar emprestado", "likewise" to "do mesmo modo", "the fog" to "a neblina", "to rely on" to "contar com",
            "the ladder" to "a escada (de mão)", "meanwhile" to "enquanto isso", "to shrink" to "encolher", "the knee" to "o joelho",
        )
        val en = repo.importDeck(listOf("Idiomas", "Inglês"), words.map {
            val why = if (it.first == "the bread") "Incontável em inglês: \"a piece of bread\", nunca \"a bread\"." else ""
            ParsedCard(it.first, it.second, listOf("vocabulário"), why)
        }).deckId
        app.repo.setTypeAnswer(en, true) // o deck de inglês pede para digitar a resposta
        // Ficha em que a caixa importa: em maiúsculas, δ (grau mínimo) viraria Δ (grau máximo).
        repo.saveCard(en, null, "O que são δ(G), Δ(G) e o grau médio d(G)?", "δ = grau mínimo, Δ = grau máximo, d(G) = 2m/n", listOf("grafos"))
        repo.importDeck(
            listOf("Idiomas", "Francês"),
            listOf(
                ParsedCard("bonjour", "olá", listOf("saudações"), "Vale para o dia todo. À noite, ao chegar, diga \"bonsoir\"; para se despedir, \"bonne nuit\"."),
                ParsedCard("merci", "obrigado", listOf("saudações")),
            ),
        )
        val anat = repo.importDeck(
            listOf("Anatomia"),
            listOf(
                ParsedCard("Maior osso do corpo", "Fêmur", listOf("ossos")),
                ParsedCard("Músculo do braço que flexiona o cotovelo", "Bíceps braquial", listOf("músculos")),
                ParsedCard("Quantos ossos tem o adulto?", "206", listOf("ossos")),
            ),
        ).deckId
        val book = repo.importDeck(listOf("Livros", "Psicologia", "Rápido e Devagar"), listOf(ParsedCard("Sistema 1", "Rápido, automático, intuitivo", emptyList()))).deckId

        // Algumas fichas já em revisão, com intervalos variados, para o histograma e as contagens.
        val now = System.currentTimeMillis()
        dao.cardsOfDeck(en).take(6).forEachIndexed { i, c ->
            val interval = listOf(1, 3, 8, 21, 40, 2)[i]
            dao.updateCard(c.copy(state = CardState.REVIEW, interval = interval, reps = 2, lapses = if (i == 2) 7 else 0, due = addDays(now, if (i < 2) 0 else interval)))
        }
        dao.cardsOfDeck(anat).forEach { dao.updateCard(it.copy(state = CardState.REVIEW, interval = 30, reps = 3, due = addDays(now, 12))) }
        dao.cardsOfDeck(book).forEach { dao.updateCard(it.copy(state = CardState.REVIEW, interval = 5, reps = 1, due = addDays(now, 2))) }
        repo.saveNote(
            book, null, io.github.lhpalma.flashcards.core.NoteType.CLOZE,
            "O Sistema 1 opera de forma {{automática}} e {{rápida}}, com pouco ou nenhum {{esforço}}.",
            "Kahneman, Rápido e Devagar, cap. 1", "", listOf("cap1"), reverse = false,
        )

        // Histórico de estudo dos últimos meses, para o mapa de calor e a sequência.
        val logs = mutableListOf<ReviewLog>()
        val enCards = dao.cardsOfDeck(en)
        for (d in 0 until 120) {
            val n = when {
                d < 9 -> 6 + (d * 7) % 25
                d % 5 == 0 || d % 7 == 3 -> 0
                else -> (d * 13) % 34
            }
            repeat(n) { k ->
                val card = enCards[(d + k) % enCards.size]
                val ms = if (card.front == "to rely on") 14_000 + k * 300 else 2_500 + ((d * 7 + k * 13) % 6) * 900
                logs += ReviewLog(cardId = card.id, deckId = en, ts = now - d * DAY_MS - k * 60_000L, grade = if (k % 5 == 0) 1 else 3, wasNew = false, durationMs = ms)
            }
        }
        dao.insertReviews(logs)
        // Ficha com imagem (um grafo K4 desenhado aqui), já em revisão para não entrar no "Estudar tudo".
        val k4 = app.media.add(drawK4())!!
        val graphs = repo.createDeck("Teoria dos Grafos")
        repo.saveCard(
            graphs, null, "Quantas arestas tem este grafo?\n${io.github.lhpalma.flashcards.core.imageMarkdown(k4, "grafo completo com 4 vértices")}",
            "6 arestas: é o K4, com n(n-1)/2 = 6", listOf("completos"),
        )
        dao.cardsOfDeck(graphs).forEach { dao.updateCard(it.copy(state = CardState.REVIEW, interval = 10, reps = 2, due = addDays(now, 10))) }
        repo.markBackup(now - 2 * DAY_MS)
        repo.setExamDate(en, addDays(now, 9) + 9 * 3_600_000L, now) // prova de inglês daqui a 9 dias
    }

    /** O grafo completo K4: quatro vértices, todos ligados entre si. */
    private fun drawK4(): ByteArray {
        val bmp = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(android.graphics.Color.WHITE)
        val line = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 8f; color = 0xFF333333.toInt() }
        val dot = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD9480F.toInt() }
        val v = listOf(150f to 80f, 450f to 80f, 450f to 320f, 150f to 320f)
        for (i in v.indices) for (j in i + 1 until v.size) c.drawLine(v[i].first, v[i].second, v[j].first, v[j].second, line)
        for ((x, y) in v) c.drawCircle(x, y, 30f, dot)
        return java.io.ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    @Test
    fun tour() {
        val app = ApplicationProvider.getApplicationContext<FlashcardsApp>()
        seed(app)
        val theme = app.repo.observeSettings().map { it.theme }
        rule.setContent {
            val t by theme.collectAsStateWithLifecycle(ThemeId.AMBER)
            FlashcardsTheme(t) { AppNav() }
        }

        waitText("INGLÊS")
        shot("01-decks")

        rule.onNodeWithText("[+] DECK").performClick()
        waitText("NOVO DECK")
        shot("02-new-deck")
        rule.onNodeWithText("CANCELAR").performClick()

        rule.onNodeWithText("▶ ESTUDAR TUDO", substring = true).performClick()
        waitText("FRENTE")
        rule.onNodeWithContentDescription("Sua resposta").performTextInput("a pao")
        shot("03-study-front")
        rule.onNodeWithText("▶ CONFERIR").performClick()
        rule.mainClock.advanceTimeBy(800)
        waitText("QUÃO BEM VOCÊ LEMBROU")
        rule.onNodeWithText("? ACERTEI, MAS CHUTEI").performClick()
        shot("04-study-back")
        rule.onNodeWithContentDescription("Bom", substring = true).performClick()
        rule.mainClock.advanceTimeBy(800)
        waitText("FRENTE")
        rule.onNodeWithContentDescription("Sair do estudo").performClick()

        waitDesc("Abrir deck Inglês")
        rule.onNodeWithContentDescription("Abrir deck Inglês").performClick()
        waitText("DISTRIBUIÇÃO POR ESTÁGIO")
        shot("05-deck")
        // Estudo personalizado: revisão rápida de uma tag. É treino, então o agendamento não pode mudar.
        val before = runBlocking { app.db.dao().allCards().associate { it.id to it.due } }
        rule.onNodeWithText("ESTUDO PERSONALIZADO").performClick()
        waitText("REVISÃO RÁPIDA")
        shot("05b-custom-study")
        rule.onNodeWithText("▶ REVISÃO RÁPIDA").performClick()
        waitText("FRENTE")
        rule.onNodeWithContentDescription("Sua resposta").performTextInput("o pao")
        rule.onNodeWithText("▶ CONFERIR").performClick()
        rule.mainClock.advanceTimeBy(800)
        waitText("QUÃO BEM VOCÊ LEMBROU")
        shot("05c-cram-back")
        rule.onNodeWithContentDescription("Acertei").performClick()
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithContentDescription("Sair do estudo").performClick()
        waitText("DISTRIBUIÇÃO POR ESTÁGIO")
        check(runBlocking { app.db.dao().allCards().associate { it.id to it.due } } == before) { "a revisão rápida mudou o agendamento" }

        // Gerar fichas com IA, com um servidor falso no lugar da API (nenhuma chamada real, nenhuma chave real).
        val api = okhttp3.mockwebserver.MockWebServer().apply { start() }
        app.generator = io.github.lhpalma.flashcards.ai.CardGenerator(api.url("/").toString().trimEnd('/'))
        app.secrets.setApiKey("sk-ant-api03-teste")
        val cardsJson = """{"cards":[
            {"type":"basic","front":"What does 'to wonder' mean?","back":"perguntar-se","explanation":"Usado para dúvidas internas: I wonder why.","tags":["verbos"]},
            {"type":"cloze","front":"{{c1::Although}} it rained, we went out.","back":"","explanation":"Although = embora, antes da oração.","tags":["conectivos"]},
            {"type":"basic","front":"Translate: the fog","back":"a neblina","explanation":"","tags":["natureza"]}
        ]}"""
        api.enqueue(
            okhttp3.mockwebserver.MockResponse().setHeader("content-type", "application/json").setBody(
                """{"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5","content":[{"type":"text","text":${kotlinx.serialization.json.JsonPrimitive(cardsJson)}}],"stop_reason":"end_turn","stop_sequence":null,"usage":{"input_tokens":10,"output_tokens":20}}""",
            ),
        )
        rule.onNodeWithText("GERAR COM IA").performClick()
        waitText("COLAR TEXTO")
        rule.onNodeWithContentDescription("Material").performTextInput("Although it rained, we went out. I wonder why the fog was so thick.")
        shot("05d-generate")
        rule.onNodeWithText("▶ GERAR FICHAS").performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithText("SALVAR", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Translate: the fog").performClick() // descarta uma
        shot("05e-generate-review")
        rule.onNodeWithText("SALVAR 2 FICHAS").performClick()
        waitText("fichas geradas com IA")
        shot("05f-deck-after-generate")

        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("δ(G), Δ(G)", substring = true))
        rule.onNodeWithText("O que são δ(G), Δ(G) e o grau médio d(G)?").assertExists() // como foi escrita, sem virar caixa-alta
        shot("05g-deck-case")
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("the bread"))
        rule.onNodeWithText("the bread").performClick()
        waitText("EDITAR FICHA")
        shot("06-card-editor")
        rule.onNodeWithText("CANCELAR").performClick()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("[+] NOVA FICHA"))
        rule.onNodeWithText("[+] NOVA FICHA").performClick()
        waitText("NOVA FICHA")
        rule.onNodeWithText("LACUNAS").performClick()
        rule.onNodeWithContentDescription("Texto").performTextInput("A mitocôndria produz {{ATP}} por {{respiração celular}}: \\(C_6H_{12}O_6 + 6O_2 \\to 6CO_2\\).")
        // Com fórmula, o editor mostra a prévia (a WebView do KaTeX; no Robolectric ela não desenha, só entra na tela).
        rule.onNodeWithText("PRÉVIA").assertExists()
        shot("06b-cloze-editor")
        rule.onNodeWithText("OCLUSÃO").performClick()
        rule.onNodeWithText("▣ ESCOLHER IMAGEM").assertExists()
        shot("06c-occlusion-editor")
        rule.onNodeWithText("CANCELAR").performClick()
        rule.onNodeWithContentDescription("Voltar").performClick()

        waitDesc("Progresso")
        rule.onNodeWithContentDescription("Progresso").performClick()
        waitText("ÚLTIMAS 22 SEMANAS")
        shot("07-progress")
        rule.onNodeWithText("PRÓXIMOS 30 DIAS").performScrollTo()
        shot("07b-progress-forecast")
        rule.onNodeWithText("AS MAIS LENTAS · LEMBRA, MAS COM ESFORÇO").performScrollTo()
        shot("07c-progress-retention-time")
        rule.onNodeWithContentDescription("Voltar").performClick()

        waitDesc("Configurações")
        rule.onNodeWithContentDescription("Configurações").performClick()
        waitText("TEMA DA TELA")
        shot("08-settings")
        rule.onNodeWithText("FSRS").performClick()
        waitText("META DE RETENÇÃO")
        rule.onNodeWithText("META DE RETENÇÃO").performScrollTo()
        shot("08b-settings-fsrs")
        rule.onNodeWithText("SÁLVIA").performScrollTo()
        rule.onNodeWithText("SÁLVIA").performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("SÁLVIA") and isSelected()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Voltar").performClick()
        waitText("INGLÊS")
        shot("09-decks-sage")

        // Fichas de lacuna: o deck mostra de onde vem cada ficha, e o estudo esconde só o trecho da vez.
        rule.onNodeWithContentDescription("Abrir deck Rápido e Devagar").performScrollTo().performClick()
        waitText("LACUNA 1")
        shot("10-deck-cloze")
        rule.onNodeWithText("▶ ESTUDAR", substring = true).performClick()
        waitText("FRENTE · LACUNA 1")
        shot("11-cloze-front")
        rule.onNodeWithText("▶ MOSTRAR RESPOSTA").performClick()
        rule.mainClock.advanceTimeBy(800)
        waitText("VERSO · LACUNA 1")
        shot("12-cloze-back")

        // "Não sei": o modo aprender mostra a explicação da ficha. Sem explicação, a IA (servidor falso) explica e a
        // explicação fica guardada na ficha.
        rule.onNodeWithContentDescription("Sair do estudo").performClick()
        waitText("DISTRIBUIÇÃO POR ESTÁGIO")
        rule.onNodeWithContentDescription("Voltar").performClick()
        waitDesc("Abrir deck Francês")
        rule.onNodeWithContentDescription("Abrir deck Francês").performScrollTo().performClick()
        waitText("DISTRIBUIÇÃO POR ESTÁGIO")
        rule.onNodeWithText("▶ ESTUDAR", substring = true).performClick()
        waitText("? NÃO SEI")
        rule.onNodeWithText("? NÃO SEI").performClick()
        rule.mainClock.advanceTimeBy(800)
        waitText("APRENDER")
        rule.onNodeWithText("ENTENDA").assertExists()
        shot("13-learn")

        app.explainer = io.github.lhpalma.flashcards.ai.Explainer(api.url("/").toString().trimEnd('/'))
        val explanation = "Merci é o agradecimento do dia a dia. Para agradecer muito, diga merci beaucoup; a resposta comum é de rien."
        api.enqueue(
            okhttp3.mockwebserver.MockResponse().setHeader("content-type", "application/json").setBody(
                """{"id":"msg_2","type":"message","role":"assistant","model":"claude-opus-5-5","content":[{"type":"text","text":${kotlinx.serialization.json.JsonPrimitive(explanation)}}],"stop_reason":"end_turn","stop_sequence":null,"usage":{"input_tokens":10,"output_tokens":20}}""",
            ),
        )
        rule.onNodeWithText("▶ ENTENDI, PRÓXIMA").performClick()
        rule.mainClock.advanceTimeBy(800)
        waitText("? NÃO SEI")
        rule.onNodeWithText("? NÃO SEI").performClick()
        rule.mainClock.advanceTimeBy(800)
        waitText("ESTA FICHA AINDA NÃO TEM EXPLICAÇÃO")
        shot("13b-learn-empty")
        rule.onNodeWithText("EXPLICAR COM IA").performClick()
        waitText("EXPLICAÇÃO DA IA")
        shot("13c-learn-ai")
        rule.onNodeWithText("GUARDAR NA FICHA").performClick()
        // Espera a gravação no banco (o texto "ENTENDA" sozinho não serve: o rodapé "LEIA, ENTENDA E SIGA" já está na tela).
        rule.waitUntil(10_000) { runBlocking { app.db.dao().allCards() }.any { it.front == "merci" && it.explanation == explanation } }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("ENTENDA").fetchSemanticsNodes().isNotEmpty() }
        check(runBlocking { app.db.dao().allReviews() }.count { it.unknown } == 1) { "o \"não sei\" de bonjour não ficou no histórico" }
        api.shutdown()

        // Imagem na ficha: a lista mostra um rótulo, o editor mostra a prévia e o estudo mostra a imagem, com zoom.
        rule.onNodeWithContentDescription("Sair do estudo").performClick()
        waitText("DISTRIBUIÇÃO POR ESTÁGIO")
        rule.onNodeWithContentDescription("Voltar").performClick()
        waitDesc("Abrir deck Teoria dos Grafos")
        rule.onNodeWithContentDescription("Abrir deck Teoria dos Grafos").performScrollTo().performClick()
        waitText("DISTRIBUIÇÃO POR ESTÁGIO")
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("[imagem: grafo completo com 4 vértices]", substring = true))
        rule.onNodeWithText("[imagem: grafo completo com 4 vértices]", substring = true).performClick()
        waitText("EDITAR FICHA")
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("grafo completo com 4 vértices").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("PRÉVIA").performScrollTo()
        shot("14-image-editor")
        rule.onNodeWithText("▣ IMAGEM").performClick()
        waitText("ESCOLHER DA GALERIA")
        shot("14b-image-dialog")
        rule.onAllNodesWithText("CANCELAR").let { it[it.fetchSemanticsNodes().size - 1].performClick() }
        rule.onNodeWithText("◇ DIAGRAMA").performClick()
        waitText("INSERIR DIAGRAMA")
        rule.onNodeWithText("AUTÔMATO").performClick()
        rule.onNodeWithText("rankdir=LR", substring = true).assertExists()
        shot("14c-diagram-dialog")
        rule.onNodeWithText("MERMAID").performClick()
        rule.onNodeWithText("SEQUÊNCIA").performClick()
        rule.onNodeWithText("sequenceDiagram", substring = true).assertExists()
        rule.onAllNodesWithText("CANCELAR").let { it[it.fetchSemanticsNodes().size - 1].performClick() }
        rule.onNodeWithText("CANCELAR").performClick()
        rule.onNodeWithText("ESTUDO PERSONALIZADO").performClick()
        waitText("REVISÃO RÁPIDA")
        rule.onNodeWithText("▶ REVISÃO RÁPIDA").performClick()
        waitText("FRENTE")
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("grafo completo com 4 vértices").fetchSemanticsNodes().isNotEmpty() }
        shot("15-image-front")
        rule.onNodeWithContentDescription("Ampliar imagem").performClick()
        waitText("PINÇA PARA AMPLIAR")
        shot("15b-image-zoom")
        rule.onNodeWithText("✕ FECHAR").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("PINÇA PARA AMPLIAR").fetchSemanticsNodes().isEmpty() }
        waitText("FRENTE")
    }
}
