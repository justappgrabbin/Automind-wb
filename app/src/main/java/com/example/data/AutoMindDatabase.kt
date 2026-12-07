package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface AutoMindDao {
    @Query("SELECT * FROM learned_solutions ORDER BY lastUsedAt DESC")
    fun observeLearnedSolutions(): Flow<List<LearnedSolutionEntity>>

    @Query("SELECT * FROM learned_solutions ORDER BY timesReused DESC, lastUsedAt DESC")
    suspend fun getAllLearnedSolutions(): List<LearnedSolutionEntity>

    @Query("SELECT * FROM learned_solutions WHERE faultSignature = :signature LIMIT 1")
    suspend fun findBySignature(signature: String): LearnedSolutionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSolution(solution: LearnedSolutionEntity): Long

    @Query("UPDATE learned_solutions SET timesReused = timesReused + 1, lastUsedAt = :now WHERE id = :id")
    suspend fun recordReuse(id: Long, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM learned_solutions WHERE id = :id")
    suspend fun deleteSolutionById(id: Long)

    @Query("DELETE FROM learned_solutions")
    suspend fun clearAllSolutions()

    @Query("SELECT * FROM execution_runs ORDER BY timestamp DESC LIMIT 50")
    fun observeExecutionRuns(): Flow<List<ExecutionRunEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRun(run: ExecutionRunEntity): Long

    @Query("DELETE FROM execution_runs")
    suspend fun clearRunHistory()
}

@Database(
    entities = [LearnedSolutionEntity::class, ExecutionRunEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AutoMindDatabase : RoomDatabase() {
    abstract fun dao(): AutoMindDao

    companion object {
        @Volatile
        private var INSTANCE: AutoMindDatabase? = null

        fun getInstance(context: Context): AutoMindDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AutoMindDatabase::class.java,
                    "automind_knowledge.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class AutoMindRepository(private val dao: AutoMindDao) {
    val learnedSolutions: Flow<List<LearnedSolutionEntity>> = dao.observeLearnedSolutions()
    val executionRuns: Flow<List<ExecutionRunEntity>> = dao.observeExecutionRuns()

    suspend fun getAllSolutions(): List<LearnedSolutionEntity> = dao.getAllLearnedSolutions()

    suspend fun saveOrUpdateSolution(
        faultSignature: String,
        category: String,
        title: String,
        patternRegex: String,
        replacementCode: String,
        requiredImport: String?,
        verifiedOnAssignment: String
    ): Boolean {
        val existing = dao.findBySignature(faultSignature)
        return if (existing != null) {
            dao.upsertSolution(
                existing.copy(
                    patternRegex = patternRegex,
                    replacementCode = replacementCode,
                    requiredImport = requiredImport,
                    lastUsedAt = System.currentTimeMillis()
                )
            )
            false
        } else {
            dao.upsertSolution(
                LearnedSolutionEntity(
                    faultSignature = faultSignature,
                    category = category,
                    title = title,
                    patternRegex = patternRegex,
                    replacementCode = replacementCode,
                    requiredImport = requiredImport,
                    verifiedOnAssignment = verifiedOnAssignment
                )
            )
            true
        }
    }

    suspend fun recordSolutionReuse(id: Long) = dao.recordReuse(id)
    suspend fun deleteSolution(id: Long) = dao.deleteSolutionById(id)
    suspend fun clearAllSolutions() = dao.clearAllSolutions()
    suspend fun recordExecutionRun(run: ExecutionRunEntity) = dao.insertRun(run)
    suspend fun clearRunHistory() = dao.clearRunHistory()
}
