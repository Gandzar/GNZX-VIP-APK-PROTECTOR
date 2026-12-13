package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "build_records")
data class BuildRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val originalFileName: String,
    val outputFileName: String,
    val outputFilePath: String,
    val originalSizeBytes: Long,
    val protectedSizeBytes: Long,
    val appliedOptionsSummary: String,
    val dexChecksumsFixed: Int,
    val arscChunksPatched: Int,
    val zipalignEntries: Int,
    val logTranscript: String,
    val timestampMillis: Long = System.currentTimeMillis()
)
