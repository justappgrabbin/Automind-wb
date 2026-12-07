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
    val patternRegex: String,
    val replacementCode: String,
    val requiredImport: String? = null,
    val timesReused: Int = 0,
    val verifiedOnAssignment: String,
    val lastUsedAt: Long = System.currentTimeMillis()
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
    val durationMs: Long,
    val summary: String,
    val timestamp: Long = System.currentTimeMillis()
)
