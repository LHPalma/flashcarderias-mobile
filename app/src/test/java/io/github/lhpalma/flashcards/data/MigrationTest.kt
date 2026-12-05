package io.github.lhpalma.flashcards.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** As migrações do banco não podem perder nada de quem já usa o app. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val name = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun `todas as migracoes levam a versao 1 ate a atual sem perder fichas`() {
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO decks (id, name, createdAt, groupId) VALUES (1, 'Inglês', 0, NULL)")
            execSQL(
                "INSERT INTO cards (id, deckId, front, back, tags, createdAt, state, ease, interval, reps, lapses, due, step) " +
                    "VALUES (10, 1, 'dog', 'cão', '[\"animais\"]', 0, 'REVIEW', 2.5, 12, 3, 1, 123, 0)",
            )
            close()
        }
        // Valida o esquema final contra o esperado pelo Room e confere os dados.
        helper.runMigrationsAndValidate(name, 10, true, *AppDatabase.MIGRATIONS).close()

        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java, name)
            .addMigrations(*AppDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        val card = runBlocking { db.dao().card(10) }!!
        assertEquals("dog", card.front)
        assertEquals(listOf("animais"), card.tags)
        assertEquals(12, card.interval)
        assertEquals("", card.explanation)
        assertEquals(false, runBlocking { db.dao().deck(1) }!!.typeAnswer)
        assertEquals(null, card.noteId) // fichas antigas continuam avulsas
        assertEquals(0, card.ord)
        assertEquals(0.0, card.stability, 0.0) // ainda sem memória do FSRS
        assertEquals(emptyList<ReviewLog>(), runBlocking { db.dao().allReviews() })
        db.close()
    }
}
