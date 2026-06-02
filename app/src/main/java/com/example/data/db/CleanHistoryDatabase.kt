package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [CleanHistoryEntity::class], version = 1, exportSchema = false)
abstract class CleanHistoryDatabase : RoomDatabase() {
    abstract fun cleanHistoryDao(): CleanHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: CleanHistoryDatabase? = null

        fun getDatabase(context: Context): CleanHistoryDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    CleanHistoryDatabase::class.java,
                    "smart_cleaner_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
