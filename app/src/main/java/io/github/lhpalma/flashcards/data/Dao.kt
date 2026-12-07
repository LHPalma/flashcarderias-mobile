package io.github.lhpalma.flashcards.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import io.github.lhpalma.flashcards.core.Answer
import io.github.lhpalma.flashcards.core.CardState
import io.github.lhpalma.flashcards.core.GradeAt
import kotlinx.coroutines.flow.Flow

/** Contagens de um deck vindas direto do SQL (sem o limite diário de fichas novas aplicado). */
data class DeckCountRow(
    val deckId: Long,
    val total: Int,
    val fresh: Int,
    val learning: Int,
    val review: Int,
    val waiting: Int,
    val nextDue: Long?,
)

data class DeckTally(val deckId: Long, val n: Int)

/** Ficha reduzida ao que as estatísticas usam. */
data class CardInfo(val id: Long, val deckId: Long, val front: String, val tags: List<String>, val state: CardState, val due: Long)

/** Ficha que veio de uma nota, reduzida ao que a regra das irmãs usa. */
data class NoteCardRow(val id: Long, val deckId: Long, val noteId: Long, val state: CardState, val due: Long)

data class CardCount(val cardId: Long, val n: Int)

@Dao
interface FlashDao {
    /* ---------- decks ---------- */

    @Query("SELECT * FROM decks")
    fun observeDecks(): Flow<List<Deck>>

    @Query("SELECT * FROM decks")
    suspend fun decks(): List<Deck>

    @Query("SELECT * FROM decks WHERE id = :id")
    fun observeDeck(id: Long): Flow<Deck?>

    @Query("SELECT * FROM decks WHERE id = :id")
    suspend fun deck(id: Long): Deck?

    @Insert
    suspend fun insertDeck(deck: Deck): Long

    @Insert
    suspend fun insertDecks(decks: List<Deck>)

    @Query("UPDATE decks SET name = :name WHERE id = :id")
    suspend fun renameDeck(id: Long, name: String)

    @Query("UPDATE decks SET examDate = :examDate WHERE id = :id")
    suspend fun setExamDate(id: Long, examDate: Long?)

    @Query("UPDATE decks SET typeAnswer = :on WHERE id = :id")
    suspend fun setTypeAnswer(id: Long, on: Boolean)

    @Query("UPDATE decks SET groupId = :groupId WHERE id = :id")
    suspend fun moveDeck(id: Long, groupId: Long?)

    @Query("UPDATE decks SET groupId = :to WHERE groupId = :from")
    suspend fun moveDecksOutOf(from: Long, to: Long?)

    @Query("DELETE FROM decks WHERE id = :id")
    suspend fun deleteDeck(id: Long)

    /* ---------- grupos ---------- */

    @Query("SELECT * FROM deck_groups")
    fun observeGroups(): Flow<List<Group>>

    @Query("SELECT * FROM deck_groups")
    suspend fun groups(): List<Group>

    @Query("SELECT * FROM deck_groups WHERE id = :id")
    fun observeGroup(id: Long): Flow<Group?>

    @Query("SELECT * FROM deck_groups WHERE id = :id")
    suspend fun group(id: Long): Group?

    @Insert
    suspend fun insertGroup(group: Group): Long

    @Insert
    suspend fun insertGroups(groups: List<Group>)

    @Query("UPDATE deck_groups SET name = :name WHERE id = :id")
    suspend fun renameGroup(id: Long, name: String)

    @Query("UPDATE deck_groups SET parentId = :parentId WHERE id = :id")
    suspend fun moveGroup(id: Long, parentId: Long?)

    @Query("UPDATE deck_groups SET parentId = :to WHERE parentId = :from")
    suspend fun moveGroupsOutOf(from: Long, to: Long?)

    @Query("DELETE FROM deck_groups WHERE id = :id")
    suspend fun deleteGroup(id: Long)

    /* ---------- fichas ---------- */

    @Query("SELECT * FROM cards WHERE deckId = :deckId ORDER BY id")
    fun observeCardsOfDeck(deckId: Long): Flow<List<Card>>

    @Query("SELECT * FROM cards WHERE deckId = :deckId")
    suspend fun cardsOfDeck(deckId: Long): List<Card>

    @Query("SELECT * FROM cards")
    suspend fun allCards(): List<Card>

    @Query("SELECT front FROM cards WHERE deckId = :deckId")
    suspend fun frontsOfDeck(deckId: Long): List<String>

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun card(id: Long): Card?

    @Insert
    suspend fun insertCard(card: Card): Long

    @Insert
    suspend fun insertCards(cards: List<Card>)

    @Update
    suspend fun updateCard(card: Card)

    @Query("DELETE FROM cards WHERE id = :id")
    suspend fun deleteCard(id: Long)

    @Query("DELETE FROM cards WHERE deckId = :deckId")
    suspend fun deleteCardsOfDeck(deckId: Long)

    @Query("SELECT COUNT(*) FROM cards WHERE state = 'REVIEW' AND interval >= 21")
    fun observeMastered(): Flow<Int>

    /**
     * Contagens por deck. Aprendizado conta pelo horário ([now]); revisão, pelo dia ([endOfDay]).
     * As que estão em aprendizado mas ainda esperam o prazo ficam em `waiting`.
     */
    @Query(
        """
        SELECT deckId,
            COUNT(*) AS total,
            SUM(CASE WHEN state = 'NEW' THEN 1 ELSE 0 END) AS fresh,
            SUM(CASE WHEN state = 'LEARNING' AND due <= :now THEN 1 ELSE 0 END) AS learning,
            SUM(CASE WHEN state = 'REVIEW' AND due <= :endOfDay THEN 1 ELSE 0 END) AS review,
            SUM(CASE WHEN state = 'LEARNING' AND due > :now THEN 1 ELSE 0 END) AS waiting,
            MIN(CASE WHEN state = 'LEARNING' AND due > :now THEN due END) AS nextDue
        FROM cards GROUP BY deckId
        """,
    )
    fun observeDeckCounts(now: Long, endOfDay: Long): Flow<List<DeckCountRow>>

    /* ---------- notas ---------- */

    @Insert
    suspend fun insertNote(note: Note): Long

    @Insert
    suspend fun insertNotes(notes: List<Note>)

    @Update
    suspend fun updateNote(note: Note)

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun note(id: Long): Note?

    @Query("SELECT * FROM notes WHERE deckId = :deckId")
    fun observeNotesOfDeck(deckId: Long): Flow<List<Note>>

    @Query("SELECT * FROM notes")
    suspend fun allNotes(): List<Note>

    @Query("SELECT front FROM notes WHERE deckId = :deckId")
    suspend fun noteFrontsOfDeck(deckId: Long): List<String>

    @Query("SELECT * FROM cards WHERE noteId = :noteId")
    suspend fun cardsOfNote(noteId: Long): List<Card>

    @Query("DELETE FROM cards WHERE noteId = :noteId")
    suspend fun deleteCardsOfNote(noteId: Long)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNote(id: Long)

    @Query("DELETE FROM notes WHERE deckId = :deckId")
    suspend fun deleteNotesOfDeck(deckId: Long)

    @Query("DELETE FROM notes")
    suspend fun clearNotes()

    /* ---------- demonstrações ---------- */

    @Query("SELECT * FROM proofs WHERE deckId = :deckId ORDER BY id")
    fun observeProofsOfDeck(deckId: Long): Flow<List<Proof>>

    @Query("SELECT * FROM proofs WHERE id = :id")
    fun observeProof(id: Long): Flow<Proof?>

    @Query("SELECT * FROM proofs WHERE id = :id")
    suspend fun proof(id: Long): Proof?

    @Query("SELECT * FROM proofs")
    suspend fun allProofs(): List<Proof>

    @Insert
    suspend fun insertProof(proof: Proof): Long

    @Insert
    suspend fun insertProofs(proofs: List<Proof>)

    @Update
    suspend fun updateProof(proof: Proof)

    @Query("DELETE FROM proofs WHERE id = :id")
    suspend fun deleteProof(id: Long)

    @Query("DELETE FROM proofs WHERE deckId = :deckId")
    suspend fun deleteProofsOfDeck(deckId: Long)

    @Query("DELETE FROM proofs")
    suspend fun clearProofs()

    /* ---------- revisões ---------- */

    @Insert
    suspend fun insertReview(review: ReviewLog): Long

    @Insert
    suspend fun insertReviews(reviews: List<ReviewLog>)

    @Query("SELECT ts, grade FROM reviews")
    fun observeGrades(): Flow<List<GradeAt>>

    @Query("SELECT deckId, COUNT(*) AS n FROM reviews WHERE ts >= :since AND wasNew = 1 GROUP BY deckId")
    fun observeNewStarted(since: Long): Flow<List<DeckTally>>

    @Query("SELECT deckId, COUNT(*) AS n FROM reviews WHERE ts >= :since AND wasNew = 1 GROUP BY deckId")
    suspend fun newStarted(since: Long): List<DeckTally>

    @Query("SELECT DISTINCT cardId FROM reviews WHERE ts >= :since")
    suspend fun studiedSince(since: Long): List<Long>

    @Query("SELECT DISTINCT cardId FROM reviews WHERE ts >= :since")
    fun observeStudiedSince(since: Long): Flow<List<Long>>

    @Query("SELECT id, deckId, noteId, state, due FROM cards WHERE noteId IS NOT NULL")
    fun observeNoteCards(): Flow<List<NoteCardRow>>

    @Query("SELECT DISTINCT cardId FROM reviews WHERE ts >= :since AND grade = 1")
    suspend fun missedSince(since: Long): List<Long>

    @Query("SELECT MIN(ts) FROM reviews")
    suspend fun firstReviewTs(): Long?

    @Query("SELECT COUNT(*) FROM reviews WHERE ts > :after")
    suspend fun reviewsAfter(after: Long): Int

    @Query("SELECT cardId, deckId, ts, grade, wasNew, durationMs, guessed, unknown FROM reviews WHERE ts >= :since")
    fun observeAnswersSince(since: Long): Flow<List<Answer>>

    @Query("SELECT id, deckId, front, tags, state, due FROM cards")
    fun observeCardInfo(): Flow<List<CardInfo>>

    @Query("SELECT COUNT(*) FROM reviews")
    fun observeReviewCount(): Flow<Int>

    @Query("SELECT * FROM reviews")
    suspend fun allReviews(): List<ReviewLog>

    /** Quantas vezes cada ficha do deck foi aberta com "Não sei". */
    @Query("SELECT cardId, COUNT(*) AS n FROM reviews WHERE deckId = :deckId AND unknown = 1 GROUP BY cardId")
    fun observeUnknownCounts(deckId: Long): Flow<List<CardCount>>

    @Query("UPDATE cards SET explanation = :text WHERE id = :cardId")
    suspend fun setCardExplanation(cardId: Long, text: String)

    @Query("UPDATE cards SET explanation = :text WHERE noteId = :noteId")
    suspend fun setNoteCardsExplanation(noteId: Long, text: String)

    @Query("UPDATE notes SET explanation = :text WHERE id = :noteId")
    suspend fun setNoteExplanation(noteId: Long, text: String)

    @Query("DELETE FROM reviews WHERE deckId = :deckId")
    suspend fun deleteReviewsOfDeck(deckId: Long)

    /* ---------- chave/valor ---------- */

    @Query("SELECT value FROM meta WHERE `key` = :key")
    fun observeMeta(key: String): Flow<String?>

    @Query("SELECT value FROM meta WHERE `key` = :key")
    suspend fun meta(key: String): String?

    @Upsert
    suspend fun putMeta(row: MetaRow)

    /* ---------- restaurar backup ---------- */

    @Query("DELETE FROM deck_groups")
    suspend fun clearGroups()

    @Query("DELETE FROM decks")
    suspend fun clearDecks()

    @Query("DELETE FROM cards")
    suspend fun clearCards()

    @Query("DELETE FROM reviews")
    suspend fun clearReviews()
}
