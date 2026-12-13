package com.example.data.local

import kotlinx.coroutines.flow.Flow

class BuildHistoryRepository(
    private val dao: BuildHistoryDao
) {
    val allRecords: Flow<List<BuildRecordEntity>> = dao.observeAllRecords()

    suspend fun insertRecord(record: BuildRecordEntity): Long = dao.insertRecord(record)

    suspend fun deleteById(id: Long) = dao.deleteRecordById(id)

    suspend fun clearAll() = dao.clearAll()
}
