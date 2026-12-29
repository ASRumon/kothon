package com.asrumon.kothon.data.database

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "history")
data class TranscriptionHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val languageCode: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY timestamp DESC LIMIT 100")
    fun getAllHistory(): Flow<List<TranscriptionHistory>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(history: TranscriptionHistory)

    @Delete
    suspend fun delete(history: TranscriptionHistory)

    @Query("DELETE FROM history")
    suspend fun clearAll()
}

@Database(entities = [TranscriptionHistory::class], version = 1, exportSchema = false)
abstract class KothonDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao

    companion object {
        @Volatile
        private var INSTANCE: KothonDatabase? = null

        fun getDatabase(context: Context): KothonDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    KothonDatabase::class.java,
                    "kothon_database"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
