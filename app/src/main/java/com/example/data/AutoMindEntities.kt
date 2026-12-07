package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "learned_solutions",
    indices = [Index(value = ["faultSignature"], unique = true)]
)
data class LearnedSolutionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val faultSignature: String,
    val category: String,
    val title: String,
    val learningLevel: Int = 1, // 1=Recall, 2=Recognition, 3=Generalization, 4=Composition, 5=Self-Extension
    val relationDescription: String = "",
    val primitivePipeline: String? = null, // e.g. "LOWERCASE>EXTRACT_WORDS>UNIQUE>SORT_ASC"
    val patternRegex: String,
    val replacementCode: String,
    val requiredImport: String? = null,
    val timesReused: Int = 0,
    val verifiedOnAssignment: String,
    val lastUsedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "failed_approaches",
    indices = [Index(value = ["faultSignature", "strategyKey"], unique = true)]
)
data class FailedApproachEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val faultSignature: String,
    val strategyKey: String,
    val conditionSummary: String,
    val failureReason: String,
    val timesAvoided: Int = 0,
    val recordedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "provenance_receipts")
data class ProvenanceReceiptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val assignmentId: String,
    val targetFile: String,
    val summary: String,
    val learningLevel: Int,
    val beforeHash: String,
    val afterHash: String,
    val beforeSource: String,
    val afterSource: String,
    val operationsCount: Int,
    val stepsExecuted: Int,
    val reverted: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "repair_checkpoints")
data class RepairCheckpointEntity(
    @PrimaryKey val assignmentId: String,
    val targetFile: String,
    val completedIterations: Int,
    val passedTests: Int,
    val totalTests: Int,
    val snapshotSource: String,
    val reason: String,
    val savedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "execution_runs")
data class ExecutionRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val assignmentId: String,
    val assignmentTitle: String,
    val verified: Boolean,
    val iterationsUsed: Int,
    val testsPassed: Int,
    val testsTotal: Int,
    val reusedLearnedCount: Int,
    val newlyLearnedCount: Int,
    val highestLearningLevel: Int = 1,
    val operationsCount: Int = 0,
    val stepsExecuted: Int = 0,
    val durationMs: Long,
    val summary: String,
    val timestamp: Long = System.currentTimeMillis()
)
