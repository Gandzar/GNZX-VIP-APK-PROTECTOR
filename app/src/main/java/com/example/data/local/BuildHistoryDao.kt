package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BuildHistoryDao {
    @Query("SELECT * FROM build_records ORDER BY timestampMillis DESC")
    fun observeAllRecords(): Flow<List<BuildRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: BuildRecordEntity): Long

    @Query("DELETE FROM build_records WHERE id = :id")
    suspend fun deleteRecordById(id: Long)

    @Query("DELETE FROM build_records")
    suspend fun clearAll()
}
