package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        NoteEntity::class,
        TranscriptSegmentEntity::class,
        TranslationRecordEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AxionDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao
    abstract fun translationDao(): TranslationDao

    companion object {
        @Volatile
        private var INSTANCE: AxionDatabase? = null

        fun getInstance(context: Context): AxionDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AxionDatabase::class.java,
                    "axion_translator.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
