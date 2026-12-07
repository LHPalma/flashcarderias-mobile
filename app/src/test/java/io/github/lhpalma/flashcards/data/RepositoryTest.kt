package io.github.lhpalma.flashcards.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.lhpalma.flashcards.core.CardState
import io.github.lhpalma.flashcards.core.DAY_MS
import io.github.lhpalma.flashcards.core.LearningMode
import io.github.lhpalma.flashcards.core.MIN
import io.github.lhpalma.flashcards.core.NoteType
import io.github.lhpalma.flashcards.core.ParsedCard
import io.github.lhpalma.flashcards.core.addDays
import io.github.lhpalma.flashcards.core.groupPath
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: Repository
    private val dao get() = db.dao()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = Repository(db)
    }

    @After fun tearDown() = db.close()

    private fun cards(n: Int, prefix: String = "f") = (1..n).map { ParsedCard("$prefix$it", "v$it", emptyList()) }

    /* ---------- grupos ---------- */

    @Test fun `ensureGroupPath cria o caminho uma vez e reaproveita sem diferenciar maiusculas`() = runBlocking {
        val a = repo.ensureGroupPath(listOf("Livros", "Psicologia"))
        val b = repo.ensureGroupPath(listOf("livros", " PSICOLOGIA "))
        assertEquals(a, b)
        assertEquals(2, dao.groups().size)
        assertEquals(listOf("Livros", "Psicologia"), groupPath(dao.groups(), a))
        assertNull(repo.ensureGroupPath(emptyList()))
    }

    @Test fun `moveGroup recusa mover para dentro de si mesmo ou de um descendente`() = runBlocking {
        val top = repo.createGroup("A")
        val child = repo.createGroup("B", top)
        for (target in listOf(top, child)) {
            try {
                repo.moveGroup(top, target)
                fail("deveria recusar")
            } catch (e: IllegalArgumentException) {
                // esperado
            }
        }
        assertNull(dao.group(top)!!.parentId)
    }

    @Test fun `deleteGroup sobe decks e subgrupos para o grupo-pai`() = runBlocking {
        val top = repo.createGroup("Top")
        val mid = repo.createGroup("Mid", top)
        val sub = repo.createGroup("Sub", mid)
        val deck = repo.createDeck("D", mid)
        repo.deleteGroup(mid)
        assertEquals(top, dao.group(sub)!!.parentId)
        assertEquals(top, dao.deck(deck)!!.groupId)
        assertEquals(2, dao.groups().size)
        repo.deleteGroup(top)
        assertNull(dao.deck(deck)!!.groupId)
        assertNull(dao.group(sub)!!.parentId)
    }

    /* ---------- importação ---------- */

    @Test fun `importDeck cria grupos, deck e fichas juntos e pula frentes repetidas`() = runBlocking {
        val r = repo.importDeck(listOf("Livros", "Psicologia", "Meu Livro"), cards(3) + ParsedCard("f1", "outra", emptyList()))
        assertEquals(3, r.added)
        assertEquals(listOf("Livros", "Psicologia"), groupPath(dao.groups(), r.groupId))
        assertEquals("Meu Livro", dao.deck(r.deckId)!!.name)
        assertEquals(1, repo.addCards(r.deckId, cards(4)))
        val solo = repo.importDeck(listOf("Solto"), cards(1))
        assertNull(solo.groupId)
    }

    @Test fun `importDeck exige um nome`() = runBlocking {
        try {
            repo.importDeck(emptyList(), cards(1))
            fail("deveria recusar")
        } catch (e: IllegalArgumentException) {
            assertEquals(0, dao.decks().size)
        }
    }

    /* ---------- fila e contagens ---------- */

    @Test fun `o limite de fichas novas vale por deck e desconta as ja iniciadas hoje`() = runBlocking {
        repo.saveSettings(Settings(newPerDay = 2))
        val a = repo.importDeck(listOf("A"), cards(5, "a")).deckId
        val b = repo.importDeck(listOf("B"), cards(5, "b")).deckId
        val now = System.currentTimeMillis()
        assertEquals(4, repo.buildQueue(null, now).size)
        assertEquals(2, repo.buildQueue(listOf(a), now).size)

        val first = repo.buildQueue(listOf(b), now).first()
        repo.gradeCard(first.id, 3, now)
        assertEquals(1, repo.buildQueue(listOf(b), now).size)
        assertEquals(1, repo.newStudiedToday(now, b))

        val counts = repo.observeCounts(flowOf(now)).first()
        assertEquals(2, counts.getValue(a).fresh)
        assertEquals(1, counts.getValue(b).fresh)
        assertEquals(5, counts.getValue(b).total)
    }

    @Test fun `estudar varios decks intercala as fichas entre eles`() = runBlocking {
        repo.saveSettings(Settings(newPerDay = 3, newOrder = io.github.lhpalma.flashcards.core.NewOrder.ADDED))
        val a = repo.importDeck(listOf("A"), cards(3, "a")).deckId
        val b = repo.importDeck(listOf("B"), cards(3, "b")).deckId
        val queue = repo.buildQueue(listOf(a, b), System.currentTimeMillis())
        assertEquals(listOf(a, b, a, b, a, b), queue.map { it.deckId })
        assertEquals(listOf("a1", "b1", "a2", "b2", "a3", "b3"), queue.map { it.front })
    }

    @Test fun `estudo por tag, so as erradas hoje e revisao rapida`() = runBlocking {
        val deck = repo.importDeck(
            listOf("D"),
            listOf(ParsedCard("a", "1", listOf("verbos")), ParsedCard("b", "2", listOf("verbos")), ParsedCard("c", "3", listOf("nomes"))),
        ).deckId
        val now = System.currentTimeMillis()
        assertEquals(listOf("a", "b"), repo.buildQueue(listOf(deck), now, "verbos").map { it.front }.sorted())
        assertEquals(listOf("c"), repo.buildQueue(listOf(deck), now, "nomes").map { it.front })

        val (a, b, c) = dao.cardsOfDeck(deck).sortedBy { it.id }
        repo.gradeCard(a.id, 1, now)
        repo.gradeCard(c.id, 1, now)
        repo.gradeCard(b.id, 3, now)
        assertEquals(listOf("a", "c"), repo.missedToday(listOf(deck), now).map { it.front }.sorted())
        assertEquals(listOf("a"), repo.missedToday(listOf(deck), now, "verbos").map { it.front })

        // A revisão rápida traz todas, inclusive as que não vencem hoje.
        assertEquals(listOf("a", "b", "c"), repo.cramCards(listOf(deck)).map { it.front }.sorted())
        assertEquals(listOf("c"), repo.cramCards(null, "nomes").map { it.front })
    }

    @Test fun `nota de lacunas cria uma ficha por lacuna e editar nao perde o agendamento`() = runBlocking {
        val deck = repo.createDeck("D")
        val id = repo.saveNote(deck, null, NoteType.CLOZE, "O {{rápido}} e o {{lento}}", "extra", "", listOf("t"), reverse = false)
        val note = dao.note(id)!!
        assertEquals("O {{c1::rápido}} e o {{c2::lento}}", note.front) // atalhos numerados ao salvar
        val cards = dao.cardsOfNote(id).sortedBy { it.ord }
        assertEquals(listOf(1, 2), cards.map { it.ord })
        assertEquals("O [...] e o lento", cards[0].front)
        assertEquals("O [rápido] e o lento\n\nextra", cards[0].back)

        // Estuda a lacuna 1, depois edita: some a lacuna 2, entra a 3. A 1 mantém o agendamento.
        val studied = repo.gradeCard(cards[0].id, 3, System.currentTimeMillis())
        repo.saveNote(deck, note, NoteType.CLOZE, "O {{c1::rápido}} e o lento {{c3::sempre}}", "", "", listOf("t"), reverse = false)
        val after = dao.cardsOfNote(id).associateBy { it.ord }
        assertEquals(setOf(1, 3), after.keys)
        assertEquals(studied.due, after.getValue(1).due)
        assertEquals(CardState.NEW, after.getValue(3).state)

        repo.deleteNote(id)
        assertEquals(0, dao.cardsOfDeck(deck).size)
        assertNull(dao.note(id))
    }

    @Test fun `oclusao cria uma ficha por grupo e editar nao perde o agendamento`() = runBlocking {
        val deck = repo.createDeck("D")
        val occ = io.github.lhpalma.flashcards.core.Occlusion(
            listOf(
                io.github.lhpalma.flashcards.core.OcclusionMask(1, 0.1f, 0.1f, 0.2f, 0.2f, "fêmur"),
                io.github.lhpalma.flashcards.core.OcclusionMask(2, 0.5f, 0.5f, 0.6f, 0.6f, "tíbia"),
            ),
        )
        val id = repo.saveNote(deck, null, NoteType.OCCLUSION, "![perna](p.png)", "", "", emptyList(), reverse = false, masks = occ.toJson())
        assertEquals(occ, io.github.lhpalma.flashcards.core.Occlusion.parse(dao.note(id)!!.masks))
        val cards = dao.cardsOfNote(id).sortedBy { it.ord }
        assertEquals(listOf(1, 2), cards.map { it.ord })
        assertEquals("fêmur", cards[0].back)
        assertEquals(setOf("p.png"), repo.usedMedia()) // a imagem da oclusão não some na limpeza

        // Estuda o grupo 1; depois apaga o grupo 2 e cria o 3. O 1 mantém o agendamento.
        val studied = repo.gradeCard(cards[0].id, 3, System.currentTimeMillis())
        val edited = occ.copy(masks = listOf(occ.masks[0], occ.masks[1].copy(n = 3, label = "fíbula")))
        repo.saveNote(deck, dao.note(id)!!, NoteType.OCCLUSION, "![perna](p.png)", "", "", emptyList(), reverse = false, masks = edited.toJson())
        val after = dao.cardsOfNote(id).associateBy { it.ord }
        assertEquals(setOf(1, 3), after.keys)
        assertEquals(studied.due, after.getValue(1).due)
        assertEquals("fíbula", after.getValue(3).back)

        // Backup leva as regiões; o .txt do Anki leva cada ficha com o texto dela.
        repo.importBackup(repo.decodeBackup(repo.encodeBackup(repo.exportBackup())))
        assertEquals(edited, io.github.lhpalma.flashcards.core.Occlusion.parse(dao.note(id)!!.masks))
        assertEquals(listOf("fêmur", "fíbula"), repo.ankiRows(deck).map { it.back })
    }

    @Test fun `importa linha com lacunas do Anki e exporta a nota uma vez so`() = runBlocking {
        val deck = repo.importDeck(
            listOf("Livro"),
            listOf(ParsedCard("{{c1::Fêmur}} é o maior {{c2::osso}}", "anatomia", listOf("ossos")), ParsedCard("a", "b", emptyList())),
        )
        assertEquals(3, deck.added) // 2 lacunas + 1 ficha comum
        assertEquals(0, repo.addCards(deck.deckId, listOf(ParsedCard("{{c1::Fêmur}} é o maior {{c2::osso}}", "x", emptyList())))) // repetida
        val rows = repo.ankiRows(deck.deckId)
        assertEquals(listOf("{{c1::Fêmur}} é o maior {{c2::osso}}", "a"), rows.map { it.front })
    }

    @Test fun `backup leva as notas e apagar o deck apaga as notas`() = runBlocking {
        val deck = repo.createDeck("D")
        val id = repo.saveNote(deck, null, NoteType.CLOZE, "{{a}} {{b}}", "", "", emptyList(), reverse = false)
        val text = repo.encodeBackup(repo.exportBackup())
        repo.importBackup(repo.decodeBackup(text))
        assertEquals("{{c1::a}} {{c2::b}}", dao.note(id)!!.front)
        assertEquals(2, dao.cardsOfNote(id).size)
        repo.deleteDeck(deck)
        assertEquals(0, dao.allNotes().size)
    }

    @Test fun `ligar a invertida numa ficha avulsa cria a irma sem perder o agendamento`() = runBlocking {
        val deck = repo.createDeck("D")
        repo.saveCard(deck, null, "dog", "cão", listOf("t"))
        val studied = repo.gradeCard(dao.cardsOfDeck(deck).single().id, 3, System.currentTimeMillis())
        val id = repo.saveNote(deck, null, NoteType.BASIC, "dog", "cão", "", listOf("t"), reverse = true, fromCard = studied)
        val cards = dao.cardsOfNote(id).sortedBy { it.ord }
        assertEquals(listOf(0, 1), cards.map { it.ord })
        assertEquals(studied.id, cards[0].id)
        assertEquals(studied.due, cards[0].due)
        assertEquals("cão" to "dog", cards[1].front to cards[1].back)

        // Desligar a invertida apaga só ela.
        repo.saveNote(deck, dao.note(id), NoteType.BASIC, "dog", "cão", "", listOf("t"), reverse = false)
        assertEquals(listOf(studied.id), dao.cardsOfDeck(deck).map { it.id })
    }

    @Test fun `fichas irmas nao vem juntas no mesmo dia, a nao ser que o ajuste mande`() = runBlocking {
        val deck = repo.createDeck("D")
        repo.saveNote(deck, null, NoteType.BASIC, "dog", "cão", "", emptyList(), reverse = true)
        repo.saveCard(deck, null, "cat", "gato", emptyList())
        val now = System.currentTimeMillis()
        val first = repo.buildQueue(listOf(deck), now)
        assertEquals(setOf("dog", "cat"), first.map { it.front }.toSet()) // a invertida fica para outro dia
        assertEquals(2, first.size)

        repo.gradeCard(first.first { it.front == "dog" }.id, 3, now) // estudou a da frente hoje: a irmã continua de fora
        assertEquals(listOf("cat"), repo.buildQueue(listOf(deck), now).map { it.front })

        repo.saveSettings(Settings(burySiblings = false))
        assertEquals(listOf("cat", "cão"), repo.buildQueue(listOf(deck), now).map { it.front }.sorted())
    }

    @Test fun `a contagem de novas da tela inicial bate com a fila quando ha irmas`() = runBlocking {
        val deck = repo.createDeck("D")
        repo.saveNote(deck, null, NoteType.CLOZE, "{{a}} {{b}} {{c}}", "", "", emptyList(), reverse = false)
        repo.saveCard(deck, null, "x", "y", emptyList())
        val now = System.currentTimeMillis()
        assertEquals(repo.buildQueue(listOf(deck), now).size, repo.observeCounts(flowOf(now)).first().getValue(deck).fresh)
        assertEquals(2, repo.observeCounts(flowOf(now)).first().getValue(deck).fresh)
        repo.saveSettings(Settings(burySiblings = false))
        assertEquals(4, repo.observeCounts(flowOf(now)).first().getValue(deck).fresh)
    }

    @Test fun `a resposta grava o tempo que levou`() = runBlocking {
        val deck = repo.importDeck(listOf("D"), cards(1)).deckId
        repo.gradeCard(dao.cardsOfDeck(deck).single().id, 3, System.currentTimeMillis(), durationMs = 4200)
        assertEquals(4200, dao.allReviews().single().durationMs)
    }

    @Test fun `chute agenda como Dificil e fica no historico`() = runBlocking {
        val deck = repo.importDeck(listOf("D"), cards(2)).deckId
        val (a, b) = dao.cardsOfDeck(deck)
        val now = System.currentTimeMillis()
        val review = { c: io.github.lhpalma.flashcards.data.Card -> c.copy(state = CardState.REVIEW, interval = 10, ease = 2.5) }
        dao.updateCard(review(a)); dao.updateCard(review(b))
        val honest = repo.gradeCard(a.id, 3, now)
        val guess = repo.gradeCard(b.id, 3, now, guessed = true)
        assertEquals(25, honest.interval)
        assertEquals(12, guess.interval) // como Difícil
        val log = dao.allReviews().single { it.cardId == b.id }
        assertEquals(3, log.grade)
        assertTrue(log.guessed)
    }

    @Test fun `modo prova espalha revisoes, limita prazos e aumenta as novas`() = runBlocking {
        repo.saveSettings(Settings(newPerDay = 2))
        val deck = repo.importDeck(listOf("D"), cards(30)).deckId
        val now = System.currentTimeMillis()
        val exam = addDays(now, 10) + 9 * 3_600_000L
        val examDay = io.github.lhpalma.flashcards.core.startOfDay(exam)
        val (r1, r2) = dao.cardsOfDeck(deck).sortedBy { it.id }
        dao.updateCard(r1.copy(state = CardState.REVIEW, interval = 40, due = addDays(now, 40)))
        dao.updateCard(r2.copy(state = CardState.REVIEW, interval = 3, due = addDays(now, 3)))

        repo.setExamDate(deck, exam, now)
        assertTrue(dao.card(r1.id)!!.due < examDay) // a de depois da prova foi trazida para antes
        assertEquals(addDays(now, 3), dao.card(r2.id)!!.due) // a que já caía antes não mudou

        // 28 novas em 10 dias: 3 por dia, acima do limite normal de 2.
        assertEquals(3, repo.observeCounts(flowOf(now)).first().getValue(deck).fresh)
        assertEquals(3, repo.buildQueue(listOf(deck), now).count { it.state == CardState.NEW })

        // Resposta "Fácil" numa revisão longa: o prazo fica antes da prova.
        val graded = repo.gradeCard(r2.id, 4, now)
        assertTrue(graded.due < examDay)

        repo.setExamDate(deck, null, now)
        assertNull(dao.deck(deck)!!.examDate)
    }

    @Test fun `ligar o FSRS calibra pelo historico e as respostas passam a usar o FSRS`() = runBlocking {
        val deck = repo.importDeck(listOf("D"), cards(2)).deckId
        val (a, b) = dao.cardsOfDeck(deck).sortedBy { it.id }
        val day = DAY_MS
        val t0 = System.currentTimeMillis() - 10 * day
        // Histórico no clássico: a ficha a foi estudada 3 vezes; a b nunca.
        repo.gradeCard(a.id, 3, t0)
        repo.gradeCard(a.id, 3, t0 + day)
        repo.gradeCard(a.id, 3, t0 + 4 * day)
        dao.updateCard(dao.card(a.id)!!.copy(stability = 0.0, difficulty = 0.0)) // como se viesse de antes do FSRS
        val dueBefore = dao.card(a.id)!!.due

        repo.saveSettings(Settings(algorithm = io.github.lhpalma.flashcards.core.Algorithm.FSRS))
        assertEquals(1, repo.calibrateFsrs())
        val calibrated = dao.card(a.id)!!
        assertTrue(calibrated.stability > 0)
        assertEquals(dueBefore, calibrated.due) // calibrar não mexe no prazo
        assertEquals(0.0, dao.card(b.id)!!.stability, 0.0) // nova continua sem memória

        val now = System.currentTimeMillis()
        val graded = repo.gradeCard(b.id, 3, now)
        assertEquals(io.github.lhpalma.flashcards.core.Fsrs.interval(io.github.lhpalma.flashcards.core.Fsrs.initialStability(3), 0.9), graded.interval)
        assertEquals(now, graded.lastReview)

        // Os campos novos vão no backup.
        val text = repo.encodeBackup(repo.exportBackup())
        repo.importBackup(repo.decodeBackup(text))
        assertEquals(calibrated.stability, dao.card(a.id)!!.stability, 1e-9)
    }

    @Test fun `contagens separam as fichas em espera e guardam a primeira a voltar`() = runBlocking {
        val deck = repo.importDeck(listOf("D"), cards(3)).deckId
        val now = System.currentTimeMillis()
        val (c1, c2, c3) = dao.cardsOfDeck(deck)
        repo.gradeCard(c1.id, 1, now) // volta em 1 min
        repo.gradeCard(c2.id, 2, now) // volta em 6 min
        dao.updateCard(c3.copy(state = CardState.LEARNING, due = now - 1)) // já venceu
        val c = repo.observeCounts(flowOf(now)).first().getValue(deck)
        assertEquals(1, c.learning)
        assertEquals(2, c.waiting)
        assertEquals(now + MIN, c.nextDue)
        assertEquals(1, c.todo)
    }

    @Test fun `revisoes vencem pelo dia`() = runBlocking {
        val deck = repo.importDeck(listOf("D"), cards(2)).deckId
        val now = System.currentTimeMillis()
        val (c1, c2) = dao.cardsOfDeck(deck)
        dao.updateCard(c1.copy(state = CardState.REVIEW, interval = 3, due = addDays(now, 0)))
        dao.updateCard(c2.copy(state = CardState.REVIEW, interval = 3, due = addDays(now, 1)))
        assertEquals(1, repo.observeCounts(flowOf(now)).first().getValue(deck).review)
    }

    /* ---------- modo de aprendizado ---------- */

    @Test fun `rigoroso grava o passo no banco e o segundo Bom gradua`() = runBlocking {
        repo.saveSettings(Settings(learningMode = LearningMode.STRICT))
        val deck = repo.importDeck(listOf("D"), cards(1)).deckId
        val card = dao.cardsOfDeck(deck).first()
        val now = System.currentTimeMillis()
        val once = repo.gradeCard(card.id, 3, now)
        assertEquals(CardState.LEARNING, once.state)
        assertEquals(1, dao.card(card.id)!!.step)
        assertEquals(CardState.REVIEW, repo.gradeCard(card.id, 3, now + 10 * MIN).state)
    }

    @Test fun `configuracoes antigas, sem o campo, usam o modo rapido`() = runBlocking {
        dao.putMeta(MetaRow("settings", """{"newPerDay":7,"dailyGoal":30,"theme":"sage"}"""))
        val s = repo.settings()
        assertEquals(LearningMode.FAST, s.learningMode)
        assertEquals(7, s.newPerDay)
        assertEquals(ThemeId.SAGE, s.theme)
    }

    /* ---------- lembrete de backup ---------- */

    @Test fun `estado do lembrete de backup`() = runBlocking {
        assertEquals(BackupState(), repo.backupState())
        val t = 1_800_000_000_000L
        repo.markBackup(t)
        repo.snoozeBackup(t)
        assertEquals(BackupState(lastAt = t, snoozeUntil = t + 3 * DAY_MS), repo.backupState())
        repo.markBackup(t + 1)
        assertNull(repo.backupState().snoozeUntil)

        dao.insertReviews(listOf(ReviewLog(cardId = 1, deckId = 1, ts = t - 10, grade = 3, wasNew = true), ReviewLog(cardId = 1, deckId = 1, ts = t + 10, grade = 3, wasNew = false)))
        val facts = repo.backupFacts(repo.backupState())
        assertEquals(t - 10, facts.firstReviewAt)
        assertEquals(1, facts.reviewsSinceLast)
    }

    /* ---------- backup ---------- */

    @Test fun `exporta e restaura com grupos, fichas, revisoes e configuracoes`() = runBlocking {
        repo.saveSettings(Settings(newPerDay = 15, theme = ThemeId.WINE, learningMode = LearningMode.STRICT))
        val r = repo.importDeck(listOf("G", "Deck"), cards(3))
        val card = dao.cardsOfDeck(r.deckId).first()
        repo.gradeCard(card.id, 3, System.currentTimeMillis())
        val text = repo.encodeBackup(repo.exportBackup())

        repo.deleteDeck(r.deckId)
        repo.saveSettings(Settings())
        repo.importBackup(repo.decodeBackup(text))

        assertEquals(1, dao.groups().size)
        assertEquals(r.groupId, dao.deck(r.deckId)!!.groupId)
        assertEquals(3, dao.cardsOfDeck(r.deckId).size)
        assertEquals(1, dao.allReviews().size)
        assertEquals(Settings(newPerDay = 15, theme = ThemeId.WINE, learningMode = LearningMode.STRICT), repo.settings())
    }

    @Test fun `explicacao e salva, editada e vai no backup`() = runBlocking {
        val deck = repo.createDeck("D")
        repo.saveCard(deck, null, "f", "v", emptyList(), "porque sim")
        val card = dao.cardsOfDeck(deck).single()
        assertEquals("porque sim", card.explanation)
        repo.saveCard(deck, card, "f", "v", emptyList(), "outro motivo")
        val text = repo.encodeBackup(repo.exportBackup())
        repo.importBackup(repo.decodeBackup(text))
        assertEquals("outro motivo", dao.card(card.id)!!.explanation)
    }

    @Test fun `le um backup feito pelo app web (versao 1, sem grupos nem step)`() = runBlocking {
        val web = """
            {"version":1,"exportedAt":1780000000000,
             "decks":[{"id":3,"name":"Inglês","createdAt":1}],
             "cards":[{"id":10,"deckId":3,"front":"dog","back":"cão","tags":["animais"],"createdAt":1,
                       "state":"review","ease":2.35,"interval":12,"reps":4,"lapses":1,"due":1780000000000}],
             "reviews":[{"id":1,"cardId":10,"deckId":3,"ts":1779990000000,"grade":3,"wasNew":false}],
             "settings":{"newPerDay":10,"dailyGoal":20,"theme":"blue"}}
        """.trimIndent()
        repo.importBackup(repo.decodeBackup(web))
        val card = dao.card(10)!!
        assertEquals(CardState.REVIEW, card.state)
        assertEquals(listOf("animais"), card.tags)
        assertEquals(0, card.step)
        assertEquals(ThemeId.BLUE, repo.settings().theme)
        assertEquals(LearningMode.FAST, repo.settings().learningMode)
        assertNull(dao.deck(3)!!.groupId)
    }

    @Test fun `o backup gerado aqui tem o formato que o app web espera`() = runBlocking {
        val deck = repo.createDeck("D")
        repo.saveCard(deck, null, "f", "v", listOf("t"))
        val text = repo.encodeBackup(repo.exportBackup())
        assertTrue(text.contains("\"version\":2"))
        assertTrue(text.contains("\"state\":\"new\""))
        assertTrue(text.contains("\"theme\":\"amber\""))
        assertTrue(text.contains("\"learningMode\":\"fast\""))
        assertTrue("deck sem grupo não grava groupId", !text.contains("groupId"))
    }

    @Test fun `recusa arquivo que nao e backup e nao mexe em nada`() = runBlocking {
        repo.createDeck("Fica")
        for (bad in listOf("{}", "não é json", """{"version":9,"exportedAt":1,"decks":[],"cards":[]}""")) {
            try {
                repo.decodeBackup(bad)
                fail("deveria recusar: $bad")
            } catch (e: InvalidBackupException) {
                assertEquals("Arquivo de backup inválido.", e.message)
            }
        }
        assertEquals(1, dao.decks().size)
    }

    /* ---------- não sei ---------- */

    @Test fun `nao sei agenda como Errei e fica marcado no historico`() = runBlocking {
        val deckId = repo.importDeck(listOf("D"), cards(2)).deckId
        val (a, b) = dao.cardsOfDeck(deckId)
        val now = 1_000_000_000_000L
        val viaUnknown = repo.gradeCard(a.id, 1, now, unknown = true)
        val viaAgain = repo.gradeCard(b.id, 1, now)
        assertEquals(viaAgain.due - now, viaUnknown.due - now) // mesmo agendamento do Errei
        val logs = dao.allReviews().associateBy { it.cardId }
        assertTrue(logs.getValue(a.id).unknown)
        assertEquals(false, logs.getValue(b.id).unknown)
        assertEquals(mapOf(a.id to 1), repo.observeUnknownCounts(deckId).first())
    }

    @Test fun `guardar explicacao numa ficha de nota vale para a nota e as irmas`() = runBlocking {
        val deckId = repo.importDeck(listOf("D"), cards(1)).deckId
        val single = dao.cardsOfDeck(deckId).single()
        repo.saveNote(deckId, null, NoteType.CLOZE, "{{c1::a}} e {{c2::b}}", "", "", emptyList(), reverse = false)
        val clozes = dao.cardsOfDeck(deckId).filter { it.noteId != null }
        assertEquals(2, clozes.size)

        repo.saveExplanation(clozes.first(), "Porque sim.")
        assertTrue(dao.cardsOfDeck(deckId).filter { it.noteId != null }.all { it.explanation == "Porque sim." })
        assertEquals("Porque sim.", repo.allNotes().single().explanation)
        assertEquals("", dao.card(single.id)!!.explanation) // a ficha avulsa não muda

        repo.saveExplanation(single, "Outra.")
        assertEquals("Outra.", dao.card(single.id)!!.explanation)
    }

    /* ---------- ordem da fila ---------- */

    @Test fun `fichas novas embaralhadas na ordem do dia ou na ordem do deck`() = runBlocking {
        val deckId = repo.importDeck(listOf("D"), cards(20)).deckId
        repo.saveSettings(Settings(newPerDay = 20))
        val now = 1_000_000_000_000L
        val byId = dao.cardsOfDeck(deckId).map { it.id }.sorted()
        val random = repo.buildQueue(listOf(deckId), now).map { it.id }
        assertEquals(io.github.lhpalma.flashcards.core.dailyShuffle(byId, io.github.lhpalma.flashcards.core.dayNumber(now)) { it }, random)
        assertTrue(random != byId)
        assertEquals(random, repo.buildQueue(listOf(deckId), now + 3_600_000).map { it.id }) // mesma ordem no mesmo dia

        repo.saveSettings(Settings(newPerDay = 20, newOrder = io.github.lhpalma.flashcards.core.NewOrder.ADDED))
        assertEquals(byId, repo.buildQueue(listOf(deckId), now).map { it.id })
    }

    @Test fun `revisao rapida vem embaralhada e o dia conta as fichas ja respondidas`() = runBlocking {
        val deckId = repo.importDeck(listOf("D"), cards(15)).deckId
        val now = System.currentTimeMillis()
        val byId = dao.cardsOfDeck(deckId).map { it.id }.sorted()
        val cram = repo.cramCards(listOf(deckId), now = now).map { it.id }
        assertEquals(byId.toSet(), cram.toSet())
        assertTrue(cram != byId)
        repo.gradeCard(byId[0], 3, now)
        repo.gradeCard(byId[1], 1, now)
        assertEquals(setOf(byId[0], byId[1]), repo.studiedToday(listOf(deckId), now))
    }

    @Test fun `embaralhado, a ficha original vem antes da invertida`() = runBlocking {
        val deck = repo.createDeck("D")
        for (w in listOf("dog", "cat", "bird", "fish")) repo.saveNote(deck, null, NoteType.BASIC, w, "$w-pt", "", emptyList(), reverse = true)
        repo.saveSettings(Settings(newPerDay = 20, burySiblings = false))
        val start = 1_000_000_000_000L
        val firsts = HashSet<String>()
        for (d in 0 until 10) {
            val q = repo.buildQueue(listOf(deck), start + d * DAY_MS)
            assertEquals(8, q.size)
            firsts += q.first().front
            for (w in listOf("dog", "cat", "bird", "fish")) {
                assertTrue(q.indexOfFirst { it.front == w } < q.indexOfFirst { it.front == "$w-pt" })
            }
        }
        assertTrue(firsts.size > 1) // a ordem muda de um dia para o outro
    }

    /* ---------- demonstrações ---------- */

    private val proofText = "Prove\n# p1\n+ a\n- b\n# p2\n+ c\n- d"

    @Test fun `errar nao volta ao comeco, e acertar a ultima fecha a tentativa`() = runBlocking {
        val deck = repo.createDeck("Probabilidade")
        val id = repo.saveProof(deck, null, proofText)
        assertNull(repo.answerProof(id, run = 0, step = 0, correct = true))
        assertNull(repo.answerProof(id, run = 0, step = 1, correct = false))
        assertEquals(1, dao.proof(id)!!.position) // continua na mesma passagem
        assertEquals("1", dao.proof(id)!!.missed)

        assertEquals(setOf(1), repo.answerProof(id, run = 0, step = 1, correct = true, now = 99))
        val done = dao.proof(id)!!
        assertEquals(0, done.position)
        assertEquals("", done.missed)
        assertEquals("1", done.lastMissed)
        assertEquals(99L, done.doneAt)
        assertEquals(1, done.runs)
    }

    @Test fun `um toque atrasado nao avanca duas vezes`() = runBlocking {
        val id = repo.saveProof(repo.createDeck("d"), null, proofText)
        repo.answerProof(id, run = 0, step = 0, correct = true)
        repo.answerProof(id, run = 0, step = 0, correct = true)
        repo.answerProof(id, run = 0, step = 0, correct = false)
        assertEquals(1, dao.proof(id)!!.position)
        assertEquals("", dao.proof(id)!!.missed)
    }

    @Test fun `mudar o texto descarta a tentativa, salvar igual nao`() = runBlocking {
        val deck = repo.createDeck("d")
        val id = repo.saveProof(deck, null, proofText)
        repo.answerProof(id, run = 0, step = 0, correct = true)
        repo.saveProof(deck, id, proofText)
        assertEquals(1, dao.proof(id)!!.position)
        repo.saveProof(deck, id, proofText + "\n- e")
        assertEquals(0, dao.proof(id)!!.position)
    }

    @Test fun `demonstracoes vao no backup, guardam as imagens e saem com o deck`() = runBlocking {
        val deck = repo.createDeck("d")
        repo.saveProof(deck, null, "Veja ![figura](abc.png)\n# p\n+ a\n- b")
        assertTrue("abc.png" in repo.usedMedia())
        val backup = repo.decodeBackup(repo.encodeBackup(repo.exportBackup()))
        assertTrue("abc.png" in backup.mediaRefs())
        repo.deleteDeck(deck)
        assertTrue(dao.allProofs().isEmpty())
        repo.importBackup(backup)
        assertEquals(1, dao.allProofs().size)
    }

    /** Termina a demonstração de duas passagens, errando antes as de [wrong]. */
    private suspend fun finish(id: Long, now: Long, vararg wrong: Int): Proof {
        val run = dao.proof(id)!!.runs
        for (step in 0..1) {
            if (step in wrong) repo.answerProof(id, run, step, correct = false, now = now)
            repo.answerProof(id, run, step, correct = true, now = now)
        }
        return dao.proof(id)!!
    }

    @Test fun `terminar marca a revisao, e o intervalo cresce quando feita no dia`() = runBlocking {
        val now = System.currentTimeMillis()
        val id = repo.saveProof(repo.createDeck("d"), null, proofText)
        assertNull(dao.proof(id)!!.due)
        val first = finish(id, now)
        assertEquals(3, first.interval)
        assertEquals(addDays(now, 3), first.due)

        val second = finish(id, first.due!!)
        assertEquals(8, second.interval)
        assertEquals(addDays(first.due!!, 8), second.due)

        val third = finish(id, second.due!!, 0, 1) // errou tudo: volta amanhã
        assertEquals(1, third.interval)
        assertEquals(addDays(second.due!!, 1), third.due)
    }

    @Test fun `refazer antes do dia nao adia, mas errar adianta`() = runBlocking {
        val now = System.currentTimeMillis()
        val id = repo.saveProof(repo.createDeck("d"), null, proofText)
        val first = finish(id, now)
        val again = finish(id, now)
        assertEquals(first.due, again.due)
        assertEquals(3, again.interval)

        val failed = finish(id, now, 0, 1)
        assertEquals(addDays(now, 1), failed.due)
    }

    @Test fun `a prova do deck aperta a revisao da demonstracao`() = runBlocking {
        val now = System.currentTimeMillis()
        val deck = repo.createDeck("d")
        val id = repo.saveProof(deck, null, proofText)
        finish(id, now)
        repo.setExamDate(deck, addDays(now, 2), now)
        assertTrue(dao.proof(id)!!.due!! < addDays(now, 2))

        val other = repo.saveProof(deck, null, proofText)
        assertTrue(finish(other, now).due!! < addDays(now, 2))
    }

    @Test fun `mudar o texto mantem a data de revisao`() = runBlocking {
        val deck = repo.createDeck("d")
        val id = repo.saveProof(deck, null, proofText)
        val done = finish(id, System.currentTimeMillis())
        repo.saveProof(deck, id, proofText + "\n- e")
        assertEquals(done.due, dao.proof(id)!!.due)
    }
}
