package com.shunkan.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.shunkan.app.data.local.entities.ExampleEntity
import com.shunkan.app.data.local.entities.KanjiEntity

@Database(
    entities = [KanjiEntity::class, ExampleEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class KanjiDatabase : RoomDatabase() {
    abstract fun kanjiDao(): KanjiDao

    companion object {
        private const val DATABASE_NAME = "shunkan_kanji.db"

        @Volatile
        private var instance: KanjiDatabase? = null

        fun getInstance(context: Context): KanjiDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    KanjiDatabase::class.java,
                    DATABASE_NAME
                ).build().also { instance = it }
            }
    }
}
