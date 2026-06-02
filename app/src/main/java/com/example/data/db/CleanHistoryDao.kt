package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CleanHistoryDao {
    @Query("SELECT * FROM clean_history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<CleanHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: CleanHistoryEntity)

    @Query("DELETE FROM clean_history")
    suspend fun clearHistory()

    @Query("SELECT SUM(totalSizeCleaned) FROM clean_history")
    fun getTotalSpaceCleanedFlow(): Flow<Long?>
}
