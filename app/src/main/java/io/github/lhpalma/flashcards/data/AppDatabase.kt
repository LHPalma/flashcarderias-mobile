package io.github.lhpalma.flashcards.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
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
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): FlashDao

    companion object {
        const val NAME = "flashcards.db"

        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME).build()
    }
}
