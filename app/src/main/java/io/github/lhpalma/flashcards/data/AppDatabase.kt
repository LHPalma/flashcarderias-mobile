package io.github.lhpalma.flashcards.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class Converters {
    private val list = ListSerializer(String.serializer())

    @TypeConverter
    fun tagsToJson(tags: List<String>): String = Json.encodeToString(list, tags)

    @TypeConverter
    fun jsonToTags(s: String): List<String> = runCatching { Json.decodeFromString(list, s) }.getOrDefault(emptyList())
}

@Database(
    entities = [Deck::class, Group::class, Card::class, ReviewLog::class, MetaRow::class, Note::class, Proof::class],
    version = 12,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): FlashDao

    companion object {
        const val NAME = "flashcards.db"

        /** v2: campo "explicação" nas fichas. As fichas que já existem ficam com a explicação vazia. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN explanation TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v3: opção "digitar a resposta" por deck (desligada nos decks que já existem). */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE decks ADD COLUMN typeAnswer INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v4: notas (lacunas e fichas invertidas). As fichas que já existem continuam avulsas, sem nota. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `deckId` INTEGER NOT NULL, " +
                        "`type` TEXT NOT NULL, `front` TEXT NOT NULL, `back` TEXT NOT NULL, `explanation` TEXT NOT NULL, " +
                        "`tags` TEXT NOT NULL, `reverse` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_deckId` ON `notes` (`deckId`)")
                db.execSQL("ALTER TABLE cards ADD COLUMN noteId INTEGER")
                db.execSQL("ALTER TABLE cards ADD COLUMN ord INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cards_noteId` ON `cards` (`noteId`)")
            }
        }

        /** v5: tempo de resposta de cada revisão (as antigas ficam com 0, "não medido"). */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reviews ADD COLUMN durationMs INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v6: marca de "acertei, mas chutei" nas revisões. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reviews ADD COLUMN guessed INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v7: data da prova por deck (modo prova). */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE decks ADD COLUMN examDate INTEGER")
            }
        }

        /** v8: memória do FSRS (estabilidade, dificuldade) e a hora da última resposta de cada ficha. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN stability REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cards ADD COLUMN difficulty REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cards ADD COLUMN lastReview INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v9: marca de "não sei" nas revisões (separa "esqueci" de "nunca soube"). */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reviews ADD COLUMN unknown INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v10: regiões escondidas das notas de oclusão de imagem. As notas que já existem ficam sem regiões. */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN masks TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v11: demonstrações em passagens, numa tabela própria. */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `proofs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `deckId` INTEGER NOT NULL, " +
                        "`source` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `position` INTEGER NOT NULL DEFAULT 0, " +
                        "`missed` TEXT NOT NULL DEFAULT '', `doneAt` INTEGER, `lastMissed` TEXT NOT NULL DEFAULT '', " +
                        "`runs` INTEGER NOT NULL DEFAULT 0)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_proofs_deckId` ON `proofs` (`deckId`)")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `proofs` ADD COLUMN `interval` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `proofs` ADD COLUMN `due` INTEGER")
            }
        }

        val MIGRATIONS = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12,
        )

        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS)
                .build()
    }
}
