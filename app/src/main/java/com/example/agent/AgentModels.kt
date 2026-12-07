package com.example.agent

import com.example.runtime.TestSuiteResult
import java.security.MessageDigest

enum class CapabilityStage(val label: String, val shortDesc: String) {
    READ("Read", "Inspect source files & workspace"),
    UNDERSTAND("Understand", "Parse AST, symbols & dependencies"),
    DIAGNOSE("Diagnose", "Locate failing function & root cause"),
    COMPOSE("Compose", "Recall, generalize, or compose primitives"),
    EXECUTE("Execute", "Run code in isolated sandbox"),
    VERIFY("Verify", "Syntax check & assert 100% tests pass"),
    CORRECT("Correct", "Adapt strategy from failure telemetry"),
    LEARN("Learn", "Retain rules, failures & self-extensions"),
    DELIVER("Deliver", "Emit SHA-256 receipt & verified diff")
}

enum class StageStatus { IDLE, RUNNING, PASSED, FAILED, RETRYING }

enum class LearningLevel(val level: Int, val label: String, val description: String) {
    L1_RECALL(1, "L1 · Recall", "Recalls exact verified repair for same function"),
    L2_RECOGNITION(2, "L2 · Recognition", "Identifies same underlying fault in a different function"),
    L3_GENERALIZATION(3, "L3 · Generalization", "Transfers relational transform across an unfamiliar project"),
    L4_COMPOSITION(4, "L4 · Composition", "Composes executable primitives into a new function"),
    L5_SELF_EXTENSION(5, "L5 · Self-Extension", "Promotes verified composition into reusable capability");

    companion object {
        fun fromInt(v: Int): LearningLevel = entries.firstOrNull { it.level == v } ?: L1_RECALL
    }
}

data class AssignmentSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val isSelfRepair: Boolean,
    val badgeTag: String? = null,
    val targetFile: String,
    val testFile: String,
    val entryCommand: String,
    val description: String,
    val initialFiles: Map<String, String>
)

data class FunctionSymbol(
    val fileName: String,
    val name: String,
    val params: List<String>,
    val line: Int,
    val calls: List<String>
)

data class WorkspaceUnderstanding(
    val files: List<String>,
    val imports: Map<String, List<String>>,
    val functions: List<FunctionSymbol>,
    val testToTargetFunctions: Map<String, List<String>>,
    val inferredRequirements: List<String>
)

data class DiagnosisReport(
    val faultSignature: String,
    val category: String,
    val targetFile: String,
    val targetFunction: String?,
    val errorLine: Int?,
    val failingTestName: String,
    val summary: String,
    val rootCause: String,
    val expected: String?,
    val actual: String?
)

data class DiffLine(
    val prefix: Char,
    val lineNumber: Int,
    val text: String
)

data class ComposedPatch(
    val targetFile: String,
    val description: String,
    val beforeSource: String,
    val afterSource: String,
    val diffLines: List<DiffLine>,
    val fromLearnedMemory: Boolean,
    val learnedRuleId: Long? = null,
    val learningLevel: LearningLevel = LearningLevel.L1_RECALL,
    val relationDescription: String = "",
    val primitivePipeline: String? = null,
    val strategyKey: String = "",
    val operationsEvaluated: Int = 1,
    val faultSignature: String,
    val category: String,
    val patternRegex: String,
    val replacementCode: String,
    val requiredImport: String? = null
)

data class LoopIterationRecord(
    val iteration: Int,
    val testsBefore: TestSuiteResult,
    val diagnosis: DiagnosisReport?,
    val patch: ComposedPatch?,
    val testsAfter: TestSuiteResult,
    val durationMs: Long,
    val operationsEvaluated: Int,
    val stepsExecuted: Int,
    val receiptId: Long? = null,
    val outcome: String
)

data class AgentRunResult(
    val assignmentId: String,
    val verified: Boolean,
    val pausedAtCheckpoint: Boolean = false,
    val resumedFromCheckpoint: Boolean = false,
    val iterations: List<LoopIterationRecord>,
    val understanding: WorkspaceUnderstanding,
    val finalTestSuite: TestSuiteResult,
    val deliveredDiff: List<DiffLine>,
    val newlyLearnedCount: Int,
    val reusedLearnedCount: Int,
    val highestLearningLevel: LearningLevel = LearningLevel.L1_RECALL,
    val totalOperations: Int = 0,
    val totalStepsExecuted: Int = 0,
    val heapDeltaKb: Long = 0,
    val stageStatuses: Map<CapabilityStage, StageStatus>,
    val totalDurationMs: Long,
    val auditReport: String
)

data class AcceptanceProofResult(
    val id: String,
    val title: String,
    val requirement: String,
    val passed: Boolean,
    val durationMs: Long,
    val evidenceSummary: String,
    val metrics: Map<String, String> = emptyMap()
)

object ProvenanceHash {
    fun sha256Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }
}

object SimpleDiff {
    fun compute(before: String, after: String): List<DiffLine> {
        val a = before.replace("\r\n", "\n").split("\n")
        val b = after.replace("\r\n", "\n").split("\n")
        val n = a.size
        val m = b.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
        val out = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < n && j < m) {
            if (a[i] == b[j]) {
                out.add(DiffLine(' ', j + 1, a[i]))
                i++; j++
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                out.add(DiffLine('-', i + 1, a[i]))
                i++
            } else {
                out.add(DiffLine('+', j + 1, b[j]))
                j++
            }
        }
        while (i < n) {
            out.add(DiffLine('-', i + 1, a[i]))
            i++
        }
        while (j < m) {
            out.add(DiffLine('+', j + 1, b[j]))
            j++
        }
        return out
    }
}
