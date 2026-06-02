package com.example.data.repository

import com.example.data.db.CleanHistoryDao
import com.example.data.db.CleanHistoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

class CleanRepository(private val cleanHistoryDao: CleanHistoryDao) {

    val allHistory: Flow<List<CleanHistoryEntity>> = cleanHistoryDao.getAllHistory()
        .flowOn(Dispatchers.IO)

    val totalSpaceCleaned: Flow<Long?> = cleanHistoryDao.getTotalSpaceCleanedFlow()
        .flowOn(Dispatchers.IO)

    suspend fun insertHistory(history: CleanHistoryEntity) {
        withContext(Dispatchers.IO) {
            cleanHistoryDao.insertHistory(history)
        }
    }

    suspend fun clearHistory() {
        withContext(Dispatchers.IO) {
            cleanHistoryDao.clearHistory()
        }
    }
}
