package io.github.lhpalma.flashcards.data

import androidx.room.withTransaction
import io.github.lhpalma.flashcards.core.dayNumber
import io.github.lhpalma.flashcards.core.dailyShuffle
import io.github.lhpalma.flashcards.core.NewOrder
import io.github.lhpalma.flashcards.core.BackupFacts
import io.github.lhpalma.flashcards.core.CardState
import io.github.lhpalma.flashcards.core.DAY_MS
import io.github.lhpalma.flashcards.core.Grade
import io.github.lhpalma.flashcards.core.NoteType
import io.github.lhpalma.flashcards.core.clozeNumbers
import io.github.lhpalma.flashcards.core.hasCloze
import io.github.lhpalma.flashcards.core.normalizeCloze
import io.github.lhpalma.flashcards.core.noteFaces
import io.github.lhpalma.flashcards.core.ParsedCard
import io.github.lhpalma.flashcards.core.ProofParse
import io.github.lhpalma.flashcards.core.parseProof
import io.github.lhpalma.flashcards.core.parseMissed
import io.github.lhpalma.flashcards.core.formatMissed
import io.github.lhpalma.flashcards.core.nextProofInterval
import io.github.lhpalma.flashcards.core.SNOOZE_DAYS
import io.github.lhpalma.flashcards.core.Memory
import io.github.lhpalma.flashcards.core.capForExam
import io.github.lhpalma.flashcards.core.addDays
import io.github.lhpalma.flashcards.core.memoryFromClassic
import io.github.lhpalma.flashcards.core.replayFsrs
import io.github.lhpalma.flashcards.core.descendantIds
import io.github.lhpalma.flashcards.core.examNewBudget
import io.github.lhpalma.flashcards.core.spreadBeforeExam
import io.github.lhpalma.flashcards.core.effectiveGrade
import io.github.lhpalma.flashcards.core.interleaveBy
import io.github.lhpalma.flashcards.core.skipSiblings
import io.github.lhpalma.flashcards.core.endOfDay
import io.github.lhpalma.flashcards.core.isDue
import io.github.lhpalma.flashcards.core.newSrs
import io.github.lhpalma.flashcards.core.startOfDay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import io.github.lhpalma.flashcards.core.imageRefs
import kotlinx.serialization.json.Json
import java.util.Locale

/** Contagens de um deck para hoje. */
data class DeckCounts(
    val total: Int,
    val fresh: Int, // novos disponíveis hoje (respeitando o limite)
    val learning: Int, // em aprendizado e já no prazo
    val review: Int,
    val waiting: Int, // em aprendizado, mas esperando o prazo (por exemplo, errou há 30 s)
    val nextDue: Long?, // quando volta a primeira das que estão esperando
) {
    val todo: Int get() = fresh + learning + review

    companion object {
        val EMPTY = DeckCounts(0, 0, 0, 0, 0, null)
    }
}

/** Aplica o limite de fichas novas do dia às contagens que vêm do banco. */
fun DeckCountRow.withBudget(newBudget: Int): DeckCounts =
    DeckCounts(total, minOf(fresh, maxOf(0, newBudget)), learning, review, waiting, nextDue)

/**
 * Quantas revisões e quantas novas de cada deck ficam para outro dia pela regra das fichas irmãs (a mesma de
 * [Repository.buildQueue]): devolve deckId → (revisões adiadas, novas adiadas).
 */
internal fun buriedByDeck(noteCards: List<NoteCardRow>, studiedToday: Set<Long>, now: Long): Map<Long, Pair<Int, Int>> {
    val seen = HashSet<Long>()
    noteCards.filter { (it.state == CardState.LEARNING && it.due <= now) || it.id in studiedToday }.mapTo(seen) { it.noteId }
    val reviews = noteCards.filter { it.state == CardState.REVIEW && it.due <= endOfDay(now) }.sortedBy { it.due }
    val fresh = noteCards.filter { it.state == CardState.NEW }.sortedBy { it.id }
    val keptReviews = skipSiblings(reviews, { it.noteId }, seen).map { it.id }.toHashSet()
    val keptFresh = skipSiblings(fresh, { it.noteId }, seen).map { it.id }.toHashSet()
    val out = HashMap<Long, Pair<Int, Int>>()
    for (c in reviews) if (c.id !in keptReviews) out[c.deckId] = (out[c.deckId] ?: (0 to 0)).let { it.first + 1 to it.second }
    for (c in fresh) if (c.id !in keptFresh) out[c.deckId] = (out[c.deckId] ?: (0 to 0)).let { it.first to it.second + 1 }
    return out
}

class InvalidBackupException : Exception("Arquivo de backup inválido.")

/** Tudo o que as telas fazem com os dados. Espelha o `db.ts` do app web. */
class Repository(private val db: AppDatabase) {
    private val dao = db.dao()

    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
        encodeDefaults = true
    }

    /* ---------- configurações ---------- */

    private fun decodeSettings(s: String?): Settings =
        s?.let { runCatching { json.decodeFromString(Settings.serializer(), it) }.getOrNull() } ?: Settings()

    fun observeSettings(): Flow<Settings> = dao.observeMeta(KEY_SETTINGS).map(::decodeSettings).distinctUntilChanged()

    suspend fun settings(): Settings = decodeSettings(dao.meta(KEY_SETTINGS))

    suspend fun saveSettings(s: Settings) {
        dao.putMeta(MetaRow(KEY_SETTINGS, json.encodeToString(Settings.serializer(), s)))
    }

    suspend fun updateSettings(transform: (Settings) -> Settings) = saveSettings(transform(settings()))

    /* ---------- observação ---------- */

    fun observeDecks() = dao.observeDecks()
    fun observeDeck(id: Long) = dao.observeDeck(id)
    fun observeGroups() = dao.observeGroups()
    fun observeGroup(id: Long) = dao.observeGroup(id)
    fun observeCardsOfDeck(deckId: Long) = dao.observeCardsOfDeck(deckId)
    fun observeGrades() = dao.observeGrades()
    fun observeMastered() = dao.observeMastered()
    fun observeAnswersSince(since: Long) = dao.observeAnswersSince(since)
    fun observeCardInfo() = dao.observeCardInfo()

    /**
     * Contagens de todos os decks. [clock] emite a hora atual de tempos em tempos: as fichas em aprendizado
     * vencem com o tempo, e sem isso a tela só se atualizaria quando algo mudasse no banco.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCounts(clock: Flow<Long>): Flow<Map<Long, DeckCounts>> = clock.flatMapLatest { now ->
        val siblings = combine(dao.observeNoteCards(), dao.observeStudiedSince(startOfDay(now))) { noteCards, studied -> noteCards to studied }
        combine(
            dao.observeDeckCounts(now, endOfDay(now)),
            dao.observeNewStarted(startOfDay(now)),
            observeSettings(),
            siblings,
            dao.observeDecks(),
        ) { rows, started, settings, (noteCards, studied), decks ->
            val startedBy = started.associate { it.deckId to it.n }
            val exams = decks.associate { it.id to it.examDate }
            val buried = if (settings.burySiblings) buriedByDeck(noteCards, studied.toHashSet(), now) else emptyMap()
            rows.associate { r ->
                val (lessReview, lessNew) = buried[r.deckId] ?: (0 to 0)
                val row = r.copy(review = r.review - lessReview, fresh = r.fresh - lessNew)
                val perDay = examNewBudget(settings.newPerDay, r.fresh, now, exams[r.deckId])
                r.deckId to row.withBudget(perDay - (startedBy[r.deckId] ?: 0))
            }
        }
    }

    /** Quantas fichas há para estudar hoje, somando todos os decks (para o lembrete). */
    suspend fun todoToday(now: Long): Int = observeCounts(flowOf(now)).first().values.sumOf { it.todo }

    /* ---------- decks e grupos ---------- */

    suspend fun createDeck(name: String, groupId: Long? = null): Long =
        dao.insertDeck(Deck(name = name.trim().ifEmpty { "Novo deck" }, createdAt = System.currentTimeMillis(), groupId = groupId))

    suspend fun renameDeck(id: Long, name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) dao.renameDeck(id, clean)
    }

    suspend fun createGroup(name: String, parentId: Long? = null): Long =
        dao.insertGroup(Group(name = name.trim().ifEmpty { "Novo grupo" }, parentId = parentId, createdAt = System.currentTimeMillis()))

    suspend fun renameGroup(id: Long, name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) dao.renameGroup(id, clean)
    }

    suspend fun moveDeck(deckId: Long, groupId: Long?) = dao.moveDeck(deckId, groupId)

    suspend fun setTypeAnswer(deckId: Long, on: Boolean) = dao.setTypeAnswer(deckId, on)

    /**
     * Marca (ou tira, com nulo) a data da prova do deck. Ao marcar, as revisões que cairiam no dia da prova ou depois
     * são espalhadas pelos dias que faltam, para tudo ser revisto antes.
     */
    suspend fun setExamDate(deckId: Long, exam: Long?, now: Long = System.currentTimeMillis()) = db.withTransaction {
        dao.setExamDate(deckId, exam)
        if (exam != null) {
            val reviews = dao.cardsOfDeck(deckId).filter { it.state == CardState.REVIEW }
            val dues = spreadBeforeExam(reviews.map { it.due }, now, exam)
            reviews.zip(dues).filter { (c, due) -> c.due != due }.forEach { (c, due) -> dao.updateCard(c.copy(due = due)) }
            val proofs = dao.allProofs().filter { it.deckId == deckId && it.due != null }
            val proofDues = spreadBeforeExam(proofs.map { it.due!! }, now, exam)
            proofs.zip(proofDues).filter { (p, due) -> p.due != due }.forEach { (p, due) -> dao.updateProof(p.copy(due = due)) }
        }
    }

    /** Decks em que se digita a resposta no estudo. */
    suspend fun typeAnswerDecks(): Set<Long> = dao.decks().filter { it.typeAnswer }.map { it.id }.toSet()

    /** Move um grupo para dentro de outro (ou para a raiz). Recusa mover para dentro de si mesmo ou de um descendente. */
    suspend fun moveGroup(id: Long, parentId: Long?) {
        if (parentId != null && parentId in descendantIds(dao.groups(), id)) {
            throw IllegalArgumentException("Não dá para mover um grupo para dentro dele mesmo.")
        }
        dao.moveGroup(id, parentId)
    }

    /** Apaga só o grupo. Subgrupos e decks dele sobem para o grupo-pai (ou para a raiz). */
    suspend fun deleteGroup(id: Long) = db.withTransaction {
        val group = dao.group(id) ?: return@withTransaction
        dao.moveGroupsOutOf(id, group.parentId)
        dao.moveDecksOutOf(id, group.parentId)
        dao.deleteGroup(id)
    }

    /** Garante que o caminho de grupos exista (ex.: ["Livros", "Psicologia"]) e devolve o último. */
    suspend fun ensureGroupPath(path: List<String>): Long? = db.withTransaction {
        fun norm(s: String) = s.trim().lowercase(Locale.forLanguageTag("pt-BR"))
        var parent: Long? = null
        for (raw in path) {
            val name = raw.trim()
            if (name.isEmpty()) continue
            val hit = dao.groups().find { it.parentId == parent && norm(it.name) == norm(name) }
            parent = hit?.id ?: createGroup(name, parent)
        }
        parent
    }

    suspend fun deleteDeck(id: Long) = db.withTransaction {
        dao.deleteCardsOfDeck(id)
        dao.deleteNotesOfDeck(id)
        dao.deleteProofsOfDeck(id)
        dao.deleteReviewsOfDeck(id)
        dao.deleteDeck(id)
    }

    /* ---------- fichas ---------- */

    /**
     * Acrescenta fichas ao deck, pulando as que têm a mesma frente de uma que já existe. Uma linha com lacunas
     * (`{{c1::...}}`, como o Anki exporta) vira uma nota de lacunas. Devolve quantas fichas entraram.
     */
    suspend fun addCards(deckId: Long, parsed: List<ParsedCard>): Int = db.withTransaction {
        val existing = (dao.frontsOfDeck(deckId) + dao.noteFrontsOfDeck(deckId)).toHashSet()
        val now = System.currentTimeMillis()
        val plain = mutableListOf<Card>()
        var fromNotes = 0
        for (p in parsed) {
            if (hasCloze(p.front)) {
                val text = normalizeCloze(p.front)
                if (!existing.add(text)) continue
                saveNote(deckId, null, NoteType.CLOZE, text, p.back, p.explanation, p.tags, reverse = false)
                fromNotes += clozeNumbers(text).size
            } else if (existing.add(p.front)) {
                plain += Card.create(deckId, p.front, p.back, p.tags, newSrs(now), now, p.explanation)
            }
        }
        dao.insertCards(plain)
        plain.size + fromNotes
    }

    /* ---------- notas ---------- */

    fun observeNotesOfDeck(deckId: Long) = dao.observeNotesOfDeck(deckId)

    suspend fun allNotes(): List<Note> = dao.allNotes()

    /**
     * Cria ou edita uma nota e acerta as fichas dela: atualiza as que continuam (sem perder o agendamento), cria as
     * novas (lacuna nova, invertida ligada) e apaga as que deixaram de existir (lacuna removida, invertida desligada).
     * [fromCard] é uma ficha avulsa que passa a ter nota (por exemplo, ao ligar a invertida): ela vira a face 0.
     * Devolve o id da nota.
     */
    suspend fun saveNote(
        deckId: Long,
        note: Note?,
        type: NoteType,
        front: String,
        back: String,
        explanation: String,
        tags: List<String>,
        reverse: Boolean,
        fromCard: Card? = null,
        masks: String = "",
    ): Long = db.withTransaction {
        val now = System.currentTimeMillis()
        val text = if (type == NoteType.CLOZE) normalizeCloze(front) else front
        val base = note ?: Note(deckId = deckId, type = type, front = "", createdAt = fromCard?.createdAt ?: now)
        val saved = base.copy(
            type = type, front = text, back = back, explanation = explanation, tags = tags,
            reverse = reverse && type == NoteType.BASIC,
            masks = if (type == NoteType.OCCLUSION) masks else "",
        )
        val id = if (note == null) dao.insertNote(saved) else saved.id.also { dao.updateNote(saved) }
        if (fromCard != null) dao.updateCard(fromCard.copy(noteId = id, ord = 0))

        val existing = dao.cardsOfNote(id).associateBy { it.ord }
        val faces = noteFaces(type, text, back, saved.reverse, saved.masks)
        for (f in faces) {
            val c = existing[f.ord]
            if (c != null) {
                dao.updateCard(c.copy(front = f.front, back = f.back, explanation = explanation, tags = tags))
            } else {
                dao.insertCard(Card.create(deckId, f.front, f.back, tags, newSrs(now), now, explanation).copy(noteId = id, ord = f.ord))
            }
        }
        val keep = faces.map { it.ord }.toSet()
        existing.values.filter { it.ord !in keep }.forEach { dao.deleteCard(it.id) }
        id
    }

    /** Apaga a nota e todas as fichas dela (o histórico de revisões fica, como ao apagar uma ficha). */
    suspend fun deleteNote(id: Long) = db.withTransaction {
        dao.deleteCardsOfNote(id)
        dao.deleteNote(id)
    }

    /**
     * Linhas para exportar no formato do Anki: cada nota sai uma vez só, com o texto original (as lacunas ficam no
     * formato `{{c1::...}}`, que o Anki entende); as fichas avulsas e as de oclusão saem como estão.
     */
    suspend fun ankiRows(deckId: Long): List<ParsedCard> {
        val notes = dao.allNotes().filter { it.deckId == deckId }.associateBy { it.id }
        val done = HashSet<Long>()
        return dao.cardsOfDeck(deckId).sortedBy { it.id }.mapNotNull { c ->
            val n = c.noteId?.let { notes[it] }
            when {
                // O Anki não tem como guardar as regiões da oclusão: cada ficha sai com o texto dela.
                n == null || n.type == NoteType.OCCLUSION -> ParsedCard(c.front, c.back, c.tags, c.explanation)
                done.add(n.id) -> ParsedCard(n.front, n.back, n.tags, n.explanation)
                else -> null
            }
        }
    }

    data class ImportResult(val deckId: Long, val groupId: Long?, val added: Int)

    /**
     * Importa um deck inteiro de uma vez: cria os grupos do caminho, o deck e todas as fichas numa só
     * transação. Ou entra tudo, ou nada. [path] é o caminho completo: os grupos e, por último, o deck.
     */
    suspend fun importDeck(path: List<String>, parsed: List<ParsedCard>): ImportResult {
        require(path.isNotEmpty()) { "O deck precisa de um nome." }
        return db.withTransaction {
            val groupId = ensureGroupPath(path.dropLast(1))
            val deckId = createDeck(path.last(), groupId)
            ImportResult(deckId, groupId, addCards(deckId, parsed))
        }
    }

    /** Cria ([card] nulo) ou edita uma ficha. */
    /**
     * Guarda uma explicação (por exemplo, a que a IA escreveu no modo aprender). Numa ficha de nota, vai para a nota
     * e para todas as fichas dela, como quando se edita a nota.
     */
    suspend fun saveExplanation(card: Card, text: String) = db.withTransaction {
        val noteId = card.noteId
        if (noteId != null) {
            dao.setNoteExplanation(noteId, text)
            dao.setNoteCardsExplanation(noteId, text)
        } else {
            dao.setCardExplanation(card.id, text)
        }
    }

    /** Quantas vezes cada ficha do deck foi aberta com "Não sei". */
    fun observeUnknownCounts(deckId: Long): Flow<Map<Long, Int>> =
        dao.observeUnknownCounts(deckId).map { rows -> rows.associate { it.cardId to it.n } }

    suspend fun saveCard(deckId: Long, card: Card?, front: String, back: String, tags: List<String>, explanation: String = "") {
        if (card != null) {
            val current = dao.card(card.id) ?: return
            dao.updateCard(current.copy(front = front, back = back, tags = tags, explanation = explanation))
        } else {
            val now = System.currentTimeMillis()
            dao.insertCard(Card.create(deckId, front, back, tags, newSrs(now), now, explanation))
        }
    }

    /** O histórico de revisões fica, para não apagar dias de estudo do mapa de calor. */
    suspend fun deleteCard(id: Long) = dao.deleteCard(id)

    suspend fun cardsOfDeck(deckId: Long) = dao.cardsOfDeck(deckId)

    /* ---------- demonstrações ---------- */

    fun observeProofsOfDeck(deckId: Long) = dao.observeProofsOfDeck(deckId)

    fun observeProof(id: Long) = dao.observeProof(id)

    /**
     * Cria ([id] nulo) ou edita uma demonstração. Mudar o texto descarta a tentativa em andamento e o último
     * resultado, que se referiam às passagens antigas.
     */
    suspend fun saveProof(deckId: Long, id: Long?, source: String): Long = db.withTransaction {
        val old = id?.let { dao.proof(it) }
        when {
            old == null -> dao.insertProof(Proof(deckId = deckId, source = source, createdAt = System.currentTimeMillis()))
            old.source == source -> old.id
            else -> old.id.also { dao.updateProof(old.copy(source = source, position = 0, missed = "", doneAt = null, lastMissed = "")) }
        }
    }

    suspend fun deleteProof(id: Long) = dao.deleteProof(id)

    /**
     * Registra a escolha na passagem [step] da tentativa [run]. Errar mantém a posição e marca a passagem; acertar a
     * última fecha a tentativa. Uma escolha atrasada (toque duplo), de uma passagem que já passou, não muda nada.
     * Ao terminar, marca a próxima revisão ([nextProofInterval]), respeitando a prova do deck. Refazer antes do dia
     * marcado só pode adiantar a revisão, nunca adiar.
     * Devolve as passagens erradas quando a tentativa termina; nulo enquanto ela continua.
     */
    suspend fun answerProof(id: Long, run: Int, step: Int, correct: Boolean, now: Long = System.currentTimeMillis()): Set<Int>? =
        db.withTransaction {
            val proof = dao.proof(id) ?: return@withTransaction null
            val steps = (parseProof(proof.source) as? ProofParse.Ok)?.proof?.steps ?: return@withTransaction null
            if (proof.runs != run || proof.position != step) return@withTransaction null
            val missed = parseMissed(proof.missed)
            when {
                !correct -> dao.updateProof(proof.copy(missed = formatMissed(missed + step))).let { null }
                step + 1 < steps.size -> dao.updateProof(proof.copy(position = step + 1)).let { null }
                else -> {
                    val early = proof.due?.takeIf { now < it }
                    var interval = nextProofInterval(proof.interval, steps.size, missed.size)
                    if (early != null) interval = minOf(interval, proof.interval)
                    var due = capForExam(addDays(now, interval), now, dao.deck(proof.deckId)?.examDate)
                    if (early != null) due = minOf(due, early)
                    dao.updateProof(
                        proof.copy(
                            position = 0, missed = "", doneAt = now, lastMissed = formatMissed(missed), runs = proof.runs + 1,
                            interval = interval, due = due,
                        ),
                    )
                    missed
                }
            }
        }

    /* ---------- fila de estudo ---------- */

    /** Quantos cartões novos já foram iniciados hoje (para respeitar o limite diário). */
    suspend fun newStudiedToday(now: Long, deckId: Long? = null): Int {
        val started = dao.newStarted(startOfDay(now))
        return if (deckId == null) started.sumOf { it.n } else started.find { it.deckId == deckId }?.n ?: 0
    }

    /**
     * Fichas na ordem de estudo: aprendizado vencido, revisões do dia, depois cartões novos.
     * [deckIds] limita a esses decks (um deck, um grupo inteiro); nulo = todos.
     * O limite de fichas novas por dia vale para cada deck, igual ao que a tela inicial mostra.
     * Com mais de um deck, revisões e novas vêm intercaladas entre os decks (um de cada, em rodízio).
     * Com [tag], só as fichas que têm essa tag. Com o ajuste "uma por dia" (padrão), as fichas irmãs (da mesma nota)
     * não vêm juntas: entra uma por nota, e nenhuma de nota que já teve ficha estudada hoje.
     */
    suspend fun buildQueue(deckIds: List<Long>?, now: Long, tag: String? = null): List<Card> {
        val all = scopeCards(deckIds, tag)
        val settings = settings()
        val learning = all.filter { it.state == CardState.LEARNING && isDue(it, now) }.sortedBy { it.due }
        val seen = HashSet<Long>()
        if (settings.burySiblings) {
            learning.mapNotNullTo(seen) { it.noteId }
            val studied = dao.studiedSince(startOfDay(now)).toHashSet()
            all.filter { it.id in studied }.mapNotNullTo(seen) { it.noteId }
        }
        fun bury(list: List<Card>) = if (settings.burySiblings) skipSiblings(list, { it.noteId }, seen) else list
        // As revisões do dia vêm embaralhadas (a ordem muda a cada dia, não a cada vez que se entra na sessão).
        val day = dayNumber(now)
        // As fichas de uma nota embaralham juntas (mesma chave) e, entre elas, a original (ord 0) vem antes da
        // invertida ou da lacuna 1 antes da 2: é a que fica quando as irmãs são adiadas.
        fun shuffled(list: List<Card>) = dailyShuffle(list.sortedWith(compareBy({ it.ord }, { it.id })), day) { c -> c.noteId?.let { -it } ?: c.id }
        val reviews = bury(shuffled(all.filter { it.state == CardState.REVIEW && isDue(it, now) }))
        val startedToday = dao.newStarted(startOfDay(now)).associate { it.deckId to it.n }
        val exams = dao.decks().associate { it.id to it.examDate }
        val newLeft = all.filter { it.state == CardState.NEW }.groupingBy { it.deckId }.eachCount()
        fun perDay(deckId: Long) = examNewBudget(settings.newPerDay, newLeft[deckId] ?: 0, now, exams[deckId])
        val newCards = all.filter { it.state == CardState.NEW }.sortedBy { it.id }
        val fresh = bury(if (settings.newOrder == NewOrder.RANDOM) shuffled(newCards) else newCards)
            .groupBy { it.deckId }
            .mapValues { (deckId, list) -> list.take(maxOf(0, perDay(deckId) - (startedToday[deckId] ?: 0))) }
            .values.flatten()
        return learning + interleaveBy(reviews) { it.deckId } + interleaveBy(fresh) { it.deckId }
    }

    /** Fichas dos decks escolhidos (nulo = todos), opcionalmente só as que têm [tag]. */
    private suspend fun scopeCards(deckIds: List<Long>?, tag: String?): List<Card> {
        val all = deckIds?.flatMap { dao.cardsOfDeck(it) } ?: dao.allCards()
        return if (tag == null) all else all.filter { tag in it.tags }
    }

    /** Fichas que você errou hoje (para o treino "só as que errei"), embaralhadas na ordem do dia. */
    suspend fun missedToday(deckIds: List<Long>?, now: Long, tag: String? = null): List<Card> {
        val missed = dao.missedSince(startOfDay(now)).toHashSet()
        return dailyShuffle(scopeCards(deckIds, tag).filter { it.id in missed }, dayNumber(now)) { it.id }
    }

    /** Todas as fichas do escopo (para a revisão rápida), embaralhadas na ordem do dia. */
    suspend fun cramCards(deckIds: List<Long>?, tag: String? = null, now: Long = System.currentTimeMillis()): List<Card> =
        dailyShuffle(scopeCards(deckIds, tag), dayNumber(now)) { it.id }

    /** Fichas do escopo já respondidas hoje (para o contador da sessão contar o dia, e não só a sessão). */
    suspend fun studiedToday(deckIds: List<Long>?, now: Long, tag: String? = null): Set<Long> {
        val studied = dao.studiedSince(startOfDay(now)).toHashSet()
        return scopeCards(deckIds, tag).mapNotNullTo(HashSet()) { c -> c.id.takeIf { it in studied } }
    }

    /**
     * Registra a resposta, atualiza o agendamento e devolve o cartão atualizado. [unknown] é o "Não sei": agenda como
     * Errei e fica marcado no histórico.
     */
    suspend fun gradeCard(cardId: Long, grade: Grade, now: Long, durationMs: Int = 0, guessed: Boolean = false, unknown: Boolean = false): Card {
        val scheduler = settings().scheduler
        return db.withTransaction {
            val card = dao.card(cardId) ?: throw IllegalStateException("Cartão não encontrado")
            val scheduled = scheduler.next(card.srs, effectiveGrade(grade, guessed), now).copy(lastReview = now)
            // Modo prova: a próxima revisão não pode passar da prova.
            val exam = dao.deck(card.deckId)?.examDate
            val capped = if (scheduled.state == CardState.REVIEW) scheduled.copy(due = capForExam(scheduled.due, now, exam)) else scheduled
            val next = card.withSrs(capped)
            dao.updateCard(next)
            dao.insertReview(
                ReviewLog(cardId = cardId, deckId = card.deckId, ts = now, grade = grade, wasNew = card.state == CardState.NEW, durationMs = durationMs, guessed = guessed && !unknown, unknown = unknown),
            )
            next
        }
    }

    /**
     * Prepara as fichas para o FSRS: as que já foram estudadas e ainda não têm memória do FSRS ganham uma, repassando
     * o histórico delas pelo algoritmo (ou, sem histórico, a partir do intervalo atual). O agendamento atual (prazo)
     * não muda: só a memória, que passa a valer na próxima resposta. Devolve quantas fichas foram calibradas.
     */
    suspend fun calibrateFsrs(): Int = db.withTransaction {
        val s = settings()
        val history = dao.allReviews().groupBy { it.cardId }
        var n = 0
        for (c in dao.allCards()) {
            if (c.state == CardState.NEW || c.stability > 0) continue
            val answers = history[c.id].orEmpty().map { it.ts to effectiveGrade(it.grade, it.guessed) }
            val replayed = replayFsrs(answers, s.learningMode, s.retention)
            val mem = replayed?.let { Memory(it.stability, it.difficulty) } ?: memoryFromClassic(c.srs)
            val last = replayed?.lastReview ?: (c.due - c.interval * DAY_MS)
            dao.updateCard(c.copy(stability = mem.stability, difficulty = mem.difficulty, lastReview = if (c.lastReview > 0) c.lastReview else last))
            n++
        }
        n
    }

    /* ---------- lembrete de backup ---------- */

    private fun decodeBackupState(s: String?): BackupState =
        s?.let { runCatching { json.decodeFromString(BackupState.serializer(), it) }.getOrNull() } ?: BackupState()

    fun observeBackupState(): Flow<BackupState> = dao.observeMeta(KEY_BACKUP).map(::decodeBackupState)

    suspend fun backupState(): BackupState = decodeBackupState(dao.meta(KEY_BACKUP))

    private suspend fun putBackupState(s: BackupState) =
        dao.putMeta(MetaRow(KEY_BACKUP, json.encodeToString(BackupState.serializer(), s)))

    /** Registra que um backup acabou de ser feito (ou restaurado: nesse caso os dados são iguais ao arquivo). */
    suspend fun markBackup(now: Long = System.currentTimeMillis()) = putBackupState(BackupState(lastAt = now))

    /** "Depois": não lembrar por alguns dias. */
    suspend fun snoozeBackup(now: Long = System.currentTimeMillis()) =
        putBackupState(backupState().copy(snoozeUntil = now + SNOOZE_DAYS * DAY_MS))

    suspend fun backupFacts(state: BackupState): BackupFacts = BackupFacts(
        firstReviewAt = dao.firstReviewTs(),
        reviewsSinceLast = state.lastAt?.let { dao.reviewsAfter(it) } ?: 0,
    )

    /** Muda sempre que há uma revisão nova: serve para refazer a conta do lembrete. */
    fun observeReviewCount() = dao.observeReviewCount()

    /** Imagens usadas por alguma ficha ou nota. */
    suspend fun usedMedia(): Set<String> = (dao.allCards().flatMap { listOf(it.front, it.back, it.explanation) } +
        dao.allNotes().flatMap { listOf(it.front, it.back, it.explanation) } +
        dao.allProofs().map { it.source }).flatMapTo(mutableSetOf()) { imageRefs(it) }

    /* ---------- backup ---------- */

    suspend fun exportBackup(): Backup = db.withTransaction {
        Backup(
            version = 2,
            exportedAt = System.currentTimeMillis(),
            groups = dao.groups(),
            decks = dao.decks(),
            cards = dao.allCards(),
            reviews = dao.allReviews(),
            settings = settings(),
            notes = dao.allNotes(),
            proofs = dao.allProofs(),
        )
    }

    fun encodeBackup(b: Backup): String = json.encodeToString(Backup.serializer(), b)

    fun decodeBackup(text: String): Backup {
        val b = try {
            json.decodeFromString(Backup.serializer(), text)
        } catch (e: Exception) {
            throw InvalidBackupException()
        }
        if (b.version != 1 && b.version != 2) throw InvalidBackupException()
        return b
    }

    /** Substitui tudo pelo conteúdo do backup. Ou entra tudo, ou nada muda. */
    suspend fun importBackup(b: Backup) = db.withTransaction {
        dao.clearGroups()
        dao.clearDecks()
        dao.clearCards()
        dao.clearReviews()
        dao.clearNotes()
        dao.clearProofs()
        dao.insertProofs(b.proofs)
        dao.insertGroups(b.groups ?: emptyList())
        dao.insertNotes(b.notes)
        dao.insertDecks(b.decks)
        dao.insertCards(b.cards)
        dao.insertReviews(b.reviews)
        saveSettings(b.settings)
    }

    companion object {
        private const val KEY_SETTINGS = "settings"
        private const val KEY_BACKUP = "backup"
    }
}
