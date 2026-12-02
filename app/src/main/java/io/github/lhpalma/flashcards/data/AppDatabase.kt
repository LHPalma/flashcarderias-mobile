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
    entities = [Deck::class, Group::class, Card::class, ReviewLog::class, MetaRow::class],
    version = 3,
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

        val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3)

        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS)
                .build()
    }
}
