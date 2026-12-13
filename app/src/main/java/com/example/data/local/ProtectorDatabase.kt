package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [BuildRecordEntity::class],
    version = 1,
    exportSchema = false
)
abstract class ProtectorDatabase : RoomDatabase() {
    abstract fun buildHistoryDao(): BuildHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: ProtectorDatabase? = null

        fun getInstance(context: Context): ProtectorDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ProtectorDatabase::class.java,
                    "gnzx_protector.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
