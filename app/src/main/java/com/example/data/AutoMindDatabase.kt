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
    // Learned Solutions & Self-Extended Capabilities (L1-L5)
    @Query("SELECT * FROM learned_solutions ORDER BY learningLevel DESC, timesReused DESC, lastUsedAt DESC")
    fun observeLearnedSolutions(): Flow<List<LearnedSolutionEntity>>

    @Query("SELECT * FROM learned_solutions ORDER BY learningLevel DESC, timesReused DESC, lastUsedAt DESC")
    suspend fun getAllLearnedSolutions(): List<LearnedSolutionEntity>

    @Query("SELECT * FROM learned_solutions WHERE faultSignature = :signature LIMIT 1")
    suspend fun findBySignature(signature: String): LearnedSolutionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSolution(solution: LearnedSolutionEntity): Long

    @Query("UPDATE learned_solutions SET timesReused = timesReused + 1, learningLevel = MAX(learningLevel, :minLevel), lastUsedAt = :now WHERE id = :id")
    suspend fun recordReuse(id: Long, minLevel: Int = 1, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM learned_solutions WHERE id = :id")
    suspend fun deleteSolutionById(id: Long)

    @Query("DELETE FROM learned_solutions")
    suspend fun clearAllSolutions()

    // Failed Approaches (Adaptation)
    @Query("SELECT * FROM failed_approaches ORDER BY recordedAt DESC LIMIT 40")
    fun observeFailedApproaches(): Flow<List<FailedApproachEntity>>

    @Query("SELECT * FROM failed_approaches WHERE faultSignature = :signature")
    suspend fun getFailedApproachesFor(signature: String): List<FailedApproachEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFailedApproach(approach: FailedApproachEntity): Long

    @Query("UPDATE failed_approaches SET timesAvoided = timesAvoided + 1 WHERE id = :id")
    suspend fun recordApproachAvoided(id: Long)

    @Query("DELETE FROM failed_approaches")
    suspend fun clearFailedApproaches()

    // Provenance Receipts (Accountability & Reversible Changes)
    @Query("SELECT * FROM provenance_receipts ORDER BY timestamp DESC LIMIT 50")
    fun observeReceipts(): Flow<List<ProvenanceReceiptEntity>>

    @Query("SELECT * FROM provenance_receipts WHERE id = :id LIMIT 1")
    suspend fun getReceiptById(id: Long): ProvenanceReceiptEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReceipt(receipt: ProvenanceReceiptEntity): Long

    @Query("UPDATE provenance_receipts SET reverted = 1 WHERE id = :id")
    suspend fun markReceiptReverted(id: Long)

    // Crash Recovery Checkpoints
    @Query("SELECT * FROM repair_checkpoints")
    fun observeCheckpoints(): Flow<List<RepairCheckpointEntity>>

    @Query("SELECT * FROM repair_checkpoints WHERE assignmentId = :assignmentId LIMIT 1")
    suspend fun getCheckpoint(assignmentId: String): RepairCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCheckpoint(checkpoint: RepairCheckpointEntity)

    @Query("DELETE FROM repair_checkpoints WHERE assignmentId = :assignmentId")
    suspend fun deleteCheckpoint(assignmentId: String)

    // Execution Runs
    @Query("SELECT * FROM execution_runs ORDER BY timestamp DESC LIMIT 50")
    fun observeExecutionRuns(): Flow<List<ExecutionRunEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRun(run: ExecutionRunEntity): Long

    @Query("DELETE FROM execution_runs")
    suspend fun clearRunHistory()
}

@Database(
    entities = [
        LearnedSolutionEntity::class,
        FailedApproachEntity::class,
        ProvenanceReceiptEntity::class,
        RepairCheckpointEntity::class,
        ExecutionRunEntity::class
    ],
    version = 2,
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
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

class AutoMindRepository(private val dao: AutoMindDao) {
    val learnedSolutions: Flow<List<LearnedSolutionEntity>> = dao.observeLearnedSolutions()
    val failedApproaches: Flow<List<FailedApproachEntity>> = dao.observeFailedApproaches()
    val receipts: Flow<List<ProvenanceReceiptEntity>> = dao.observeReceipts()
    val checkpoints: Flow<List<RepairCheckpointEntity>> = dao.observeCheckpoints()
    val executionRuns: Flow<List<ExecutionRunEntity>> = dao.observeExecutionRuns()

    suspend fun getAllSolutions(): List<LearnedSolutionEntity> = dao.getAllLearnedSolutions()

    suspend fun saveOrUpdateSolution(
        faultSignature: String,
        category: String,
        title: String,
        learningLevel: Int,
        relationDescription: String,
        primitivePipeline: String?,
        patternRegex: String,
        replacementCode: String,
        requiredImport: String?,
        verifiedOnAssignment: String
    ): Boolean {
        val existing = dao.findBySignature(faultSignature)
        return if (existing != null) {
            dao.upsertSolution(
                existing.copy(
                    learningLevel = maxOf(existing.learningLevel, learningLevel),
                    relationDescription = relationDescription.ifBlank { existing.relationDescription },
                    primitivePipeline = primitivePipeline ?: existing.primitivePipeline,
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
                    learningLevel = learningLevel,
                    relationDescription = relationDescription,
                    primitivePipeline = primitivePipeline,
                    patternRegex = patternRegex,
                    replacementCode = replacementCode,
                    requiredImport = requiredImport,
                    verifiedOnAssignment = verifiedOnAssignment
                )
            )
            true
        }
    }

    suspend fun recordSolutionReuse(id: Long, achievedLevel: Int = 1) = dao.recordReuse(id, achievedLevel)
    suspend fun deleteSolution(id: Long) = dao.deleteSolutionById(id)
    suspend fun clearAllSolutions() {
        dao.clearAllSolutions()
        dao.clearFailedApproaches()
    }

    suspend fun getFailedApproaches(faultSignature: String): List<FailedApproachEntity> =
        dao.getFailedApproachesFor(faultSignature)

    suspend fun recordFailedApproach(
        faultSignature: String,
        strategyKey: String,
        conditionSummary: String,
        failureReason: String
    ) {
        dao.upsertFailedApproach(
            FailedApproachEntity(
                faultSignature = faultSignature,
                strategyKey = strategyKey,
                conditionSummary = conditionSummary,
                failureReason = failureReason
            )
        )
    }

    suspend fun recordAvoidedFailedApproach(id: Long) = dao.recordApproachAvoided(id)

    suspend fun insertReceipt(receipt: ProvenanceReceiptEntity): Long = dao.insertReceipt(receipt)
    suspend fun getReceipt(id: Long): ProvenanceReceiptEntity? = dao.getReceiptById(id)
    suspend fun markReceiptReverted(id: Long) = dao.markReceiptReverted(id)

    suspend fun saveCheckpoint(checkpoint: RepairCheckpointEntity) = dao.saveCheckpoint(checkpoint)
    suspend fun getCheckpoint(assignmentId: String): RepairCheckpointEntity? = dao.getCheckpoint(assignmentId)
    suspend fun clearCheckpoint(assignmentId: String) = dao.deleteCheckpoint(assignmentId)

    suspend fun recordExecutionRun(run: ExecutionRunEntity) = dao.insertRun(run)
    suspend fun clearRunHistory() = dao.clearRunHistory()
}
