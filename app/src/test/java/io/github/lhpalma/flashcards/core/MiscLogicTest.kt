package io.github.lhpalma.flashcards.core

import io.github.lhpalma.flashcards.data.BackupState
import io.github.lhpalma.flashcards.data.Deck
import io.github.lhpalma.flashcards.data.Group
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AnkiTest {
    private val sample = listOf(
        "#separator:tab", "#html:true", "#notetype:Basic", "#deck:Idiomas::Francês", "#tags column:3",
        "Bonjour<br>(de manhã)\tOlá\tsaudações", "Merci\tObrigado\tsaudações cortesia", "Frente sem verso", "",
    ).joinToString("\n")

    @Test fun `le cabecalho, tags e campos`() {
        val r = parseAnki("#separator:tab\n#html:true\n#deck:Livros::Meu Livro\n#tags column:3\nP?\tR<br>2\tx y\n")
        assertEquals("Meu Livro", r.deckName)
        assertEquals(listOf(ParsedCard("P?", "R\n2", listOf("x", "y"))), r.cards)
    }

    @Test fun `ignora linhas vazias ou sem verso`() {
        assertEquals(0, parseAnki("só uma coluna\n\n\tvazio\n").cards.size)
    }

    @Test fun `importa varias fichas e pula a linha sem verso`() {
        val r = parseAnki(sample)
        assertEquals("Francês", r.deckName)
        assertEquals(listOf("Idiomas", "Francês"), r.deckPath)
        assertEquals(
            listOf(
                ParsedCard("Bonjour\n(de manhã)", "Olá", listOf("saudações")),
                ParsedCard("Merci", "Obrigado", listOf("saudações", "cortesia")),
            ),
            r.cards,
        )
    }

    @Test fun `exportar e importar de novo preserva os cartoes`() {
        val back = parseAnki(toAnki("D", listOf(ParsedCard("a\tb", "linha1\nlinha2", listOf("t1")))))
        assertEquals(ParsedCard("a b", "linha1\nlinha2", listOf("t1")), back.cards[0])
    }

    @Test fun `explicacao vai numa terceira coluna e as tags passam para a quarta`() {
        val cards = listOf(ParsedCard("f", "v", listOf("t"), "porque sim"), ParsedCard("g", "w", emptyList()))
        val text = toAnki("D", cards)
        assertTrue(text.contains("#tags column:4"))
        assertEquals(cards, parseAnki(text).cards)
    }

    @Test fun `sem explicacao o arquivo continua com 3 colunas`() {
        assertTrue(toAnki("D", listOf(ParsedCard("f", "v", listOf("t")))).contains("#tags column:3"))
        assertEquals("", parseAnki("#tags column:3\nf\tv\tt\n").cards[0].explanation)
    }

    @Test fun `htmlToText remove tags e decodifica entidades`() {
        assertEquals("a & b c", htmlToText("<b>a</b> &amp; b&nbsp;c"))
    }

    @Test fun `slug tira acentos e simbolos`() {
        assertEquals("ingles-basico", slug("Inglês Básico!"))
        assertEquals("deck", slug("???"))
    }
}

class GroupsTest {
    private fun g(id: Long, name: String, parentId: Long? = null) = Group(id, name, parentId, 0)
    private fun d(id: Long, name: String, groupId: Long? = null) = Deck(id, name, 0, groupId)
    private val groups = listOf(g(1, "Livros"), g(2, "Psicologia", 1), g(3, "Idiomas"), g(4, "Francês", 3))
    private val decks = listOf(d(10, "O Que o Corpo Fala", 2), d(11, "Outro livro", 1), d(12, "Anatomia"), d(13, "Verbos", 4))

    @Test fun `aninha grupos e decks em ordem alfabetica`() {
        val t = buildTree(groups, decks)
        assertEquals(listOf("Idiomas", "Livros"), t.roots.map { it.group.name })
        val livros = t.roots[1]
        assertEquals(listOf("Psicologia"), livros.children.map { it.group.name })
        assertEquals(listOf("Outro livro"), livros.decks.map { it.name })
        assertEquals(listOf("O Que o Corpo Fala"), livros.children[0].decks.map { it.name })
        assertEquals(listOf("Anatomia"), t.looseDecks.map { it.name })
    }

    @Test fun `junta os decks de todo o subgrupo`() {
        val t = buildTree(groups, decks)
        assertEquals(listOf(10L, 11L), subtreeDeckIds(findNode(t.roots, 1)!!).sorted())
        assertEquals(listOf(13L), subtreeDeckIds(findNode(t.roots, 4)!!))
    }

    @Test fun `ordena numeros de forma natural e ignora acentos e caixa`() {
        assertEquals(listOf("Cap 2", "Cap 10"), buildTree(emptyList(), listOf(d(1, "Cap 10"), d(2, "Cap 2"))).looseDecks.map { it.name })
        assertEquals(listOf("abc", "Ábd"), buildTree(emptyList(), listOf(d(1, "Ábd"), d(2, "abc"))).looseDecks.map { it.name })
    }

    @Test fun `dados ruins nao quebram a arvore`() {
        val t = buildTree(listOf(g(1, "Órfão", 99)), listOf(d(1, "X", 77)))
        assertEquals(listOf("Órfão"), t.roots.map { it.group.name })
        assertEquals(1, t.looseDecks.size)
        val cyc = listOf(g(1, "A", 2), g(2, "B", 1))
        val t2 = buildTree(cyc, emptyList())
        assertEquals(2, t2.roots.size)
        assertTrue(t2.roots.all { it.children.isEmpty() })
        assertTrue(groupPath(cyc, 1).size <= 2)
    }

    @Test fun `caminhos e selecao`() {
        assertEquals(listOf("Livros", "Psicologia"), groupPath(groups, 2))
        assertEquals(emptyList<String>(), groupPath(groups, null))
        assertEquals(emptyList<String>(), groupPath(groups, 999))
        assertEquals(setOf(1L, 2L), descendantIds(groups, 1))
        assertEquals(setOf(4L), descendantIds(groups, 4))
        assertEquals(
            listOf("Idiomas" to 0, "Idiomas / Francês" to 1, "Livros" to 0, "Livros / Psicologia" to 1),
            groupOptions(groups).map { it.label to it.depth },
        )
        assertEquals(listOf(3L, 4L), groupOptions(groups, descendantIds(groups, 1)).map { it.id })
    }
}

class BackupReminderTest {
    private val now = 1_795_000_000_000L
    private fun facts(first: Long? = now - 30 * DAY_MS, since: Int = 40) = BackupFacts(first, since)

    @Test fun `sem estudo nao avisa`() {
        assertEquals(Reminder.Hidden, backupReminder(BackupState(), BackupFacts(null, 0), now))
    }

    @Test fun `nunca fez backup so avisa depois de 7 dias de estudo`() {
        assertEquals(Reminder.Hidden, backupReminder(BackupState(), facts(now - 6 * DAY_MS), now))
        assertEquals(Reminder.Show(true, 7), backupReminder(BackupState(), facts(now - 7 * DAY_MS), now))
        assertEquals(Reminder.Show(true, 40), backupReminder(BackupState(), facts(now - 40 * DAY_MS), now))
    }

    @Test fun `ja fez backup avisa depois de 14 dias se estudou desde entao`() {
        val s = BackupState(lastAt = now - 15 * DAY_MS)
        assertEquals(Reminder.Show(false, 15), backupReminder(s, facts(since = 12), now))
        assertEquals(Reminder.Hidden, backupReminder(s, facts(since = 0), now))
        assertEquals(Reminder.Hidden, backupReminder(BackupState(lastAt = now - 13 * DAY_MS), facts(since = 12), now))
    }

    @Test fun `Depois silencia por um tempo`() {
        val s = BackupState(lastAt = now - 20 * DAY_MS, snoozeUntil = now + 2 * DAY_MS)
        assertEquals(Reminder.Hidden, backupReminder(s, facts(), now))
        assertTrue(backupReminder(s, facts(), now + 3 * DAY_MS) is Reminder.Show)
    }

    @Test fun `ago e formatBytes`() {
        assertEquals("nunca", ago(null, now))
        assertEquals("hoje", ago(now - 3_600_000, now))
        assertEquals("ontem", ago(now - DAY_MS - 1000, now))
        assertEquals("há 5 dias", ago(now - 5 * DAY_MS, now))
        assertEquals("512 B", formatBytes(512))
        assertEquals("2 KB", formatBytes(2048))
        assertEquals("5,3 MB", formatBytes(5L * 1024 * 1024 + 300_000))
    }
}

class StatsTest {
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) =
        LocalDateTime.of(y, m, d, h, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val now = at(2026, 11, 18) // quarta-feira
    private fun logs(vararg ts: Long) = ts.map { GradeAt(it, 3) }

    @Test fun `conta revisoes e acertos por dia`() {
        val m = tally(listOf(GradeAt(at(2026, 11, 18, 8), 1), GradeAt(at(2026, 11, 18, 9), 3), GradeAt(at(2026, 11, 18, 23), 4)))
        assertEquals(DayStat(3, 2), m["2026-11-18"])
    }

    @Test fun `sequencia`() {
        assertEquals(3, currentStreak(tally(logs(at(2026, 11, 16), at(2026, 11, 17), at(2026, 11, 18))), now))
        assertEquals(2, currentStreak(tally(logs(at(2026, 11, 16), at(2026, 11, 17))), now))
        assertEquals(1, currentStreak(tally(logs(at(2026, 11, 15), at(2026, 11, 18))), now))
        assertEquals(0, currentStreak(emptyMap(), now))
        assertEquals(3, bestStreak(tally(logs(at(2026, 10, 30), at(2026, 10, 31), at(2026, 11, 1)))))
        assertEquals(3, bestStreak(tally(logs(at(2026, 11, 1), at(2026, 11, 2), at(2026, 11, 5), at(2026, 11, 6), at(2026, 11, 7)))))
    }

    @Test fun `mapa de calor tem 22 colunas e termina na semana de hoje`() {
        val cols = buildHeatmap(emptyMap(), now)
        assertEquals(22, cols.size)
        assertTrue(cols.all { it.size == 7 })
        val last = cols[21]
        assertEquals(0, last[0].date.weekdayIndex())
        assertNotNull(last.find { it.key == dayKey(now) })
        assertEquals(false, last[3].future)
        assertEquals(true, last[4].future)
        val cell = buildHeatmap(tally(logs(now, now, now)), now)[21][3]
        assertEquals(3, cell.n)
        assertEquals(1, cell.level)
    }

    @Test fun `niveis e estagios`() {
        assertEquals(listOf(0, 1, 1, 2, 2, 3, 3, 4), listOf(0, 1, 4, 5, 14, 15, 29, 30).map(::heatLevel))
        val b = stageBuckets(
            listOf(
                CardState.NEW to 0, CardState.LEARNING to 0, CardState.REVIEW to 1,
                CardState.REVIEW to 5, CardState.REVIEW to 20, CardState.REVIEW to 90,
            ),
        )
        assertEquals(listOf(1, 1, 1, 1, 1, 1), b.map { it.count })
    }
}
