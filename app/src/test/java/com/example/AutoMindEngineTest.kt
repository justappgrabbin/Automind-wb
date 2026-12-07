package com.example

import com.example.agent.AcceptanceProofRunner
import com.example.agent.AutoMindEngine
import com.example.agent.BuiltInAssignments
import com.example.data.AutoMindDao
import com.example.data.AutoMindRepository
import com.example.data.ExecutionRunEntity
import com.example.data.FailedApproachEntity
import com.example.data.LearnedSolutionEntity
import com.example.data.ProvenanceReceiptEntity
import com.example.data.RepairCheckpointEntity
import com.example.data.WorkspaceStore
import com.example.runtime.PyEvaluator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class AutoMindEngineTest {

    private class FakeAutoMindDao : AutoMindDao {
        private var nextSolId = 1L
        private var nextFailId = 1L
        private var nextRcptId = 1L
        private val solutions = mutableListOf<LearnedSolutionEntity>()
        private val failed = mutableListOf<FailedApproachEntity>()
        private val receipts = mutableListOf<ProvenanceReceiptEntity>()
        private val checkpoints = linkedMapOf<String, RepairCheckpointEntity>()
        private val runs = mutableListOf<ExecutionRunEntity>()

        private val solutionsFlow = MutableStateFlow<List<LearnedSolutionEntity>>(emptyList())
        private val failedFlow = MutableStateFlow<List<FailedApproachEntity>>(emptyList())
        private val receiptsFlow = MutableStateFlow<List<ProvenanceReceiptEntity>>(emptyList())
        private val checkpointsFlow = MutableStateFlow<List<RepairCheckpointEntity>>(emptyList())
        private val runsFlow = MutableStateFlow<List<ExecutionRunEntity>>(emptyList())

        override fun observeLearnedSolutions(): Flow<List<LearnedSolutionEntity>> = solutionsFlow
        override suspend fun getAllLearnedSolutions(): List<LearnedSolutionEntity> =
            solutions.sortedWith(compareByDescending<LearnedSolutionEntity> { it.learningLevel }.thenByDescending { it.timesReused })

        override suspend fun findBySignature(signature: String): LearnedSolutionEntity? =
            solutions.firstOrNull { it.faultSignature == signature }

        override suspend fun upsertSolution(solution: LearnedSolutionEntity): Long {
            val idx = solutions.indexOfFirst { it.faultSignature == solution.faultSignature }
            return if (idx >= 0) {
                solutions[idx] = solution
                solutionsFlow.value = solutions.toList()
                solution.id
            } else {
                val id = nextSolId++
                solutions.add(solution.copy(id = id))
                solutionsFlow.value = solutions.toList()
                id
            }
        }

        override suspend fun recordReuse(id: Long, minLevel: Int, now: Long) {
            val idx = solutions.indexOfFirst { it.id == id }
            if (idx >= 0) {
                val cur = solutions[idx]
                solutions[idx] = cur.copy(
                    timesReused = cur.timesReused + 1,
                    learningLevel = maxOf(cur.learningLevel, minLevel),
                    lastUsedAt = now
                )
                solutionsFlow.value = solutions.toList()
            }
        }

        override suspend fun deleteSolutionById(id: Long) {
            solutions.removeAll { it.id == id }
            solutionsFlow.value = solutions.toList()
        }

        override suspend fun clearAllSolutions() {
            solutions.clear()
            solutionsFlow.value = emptyList()
        }

        override fun observeFailedApproaches(): Flow<List<FailedApproachEntity>> = failedFlow
        override suspend fun getFailedApproachesFor(signature: String): List<FailedApproachEntity> =
            failed.filter { it.faultSignature == signature }

        override suspend fun upsertFailedApproach(approach: FailedApproachEntity): Long {
            val idx = failed.indexOfFirst { it.faultSignature == approach.faultSignature && it.strategyKey == approach.strategyKey }
            return if (idx >= 0) {
                failed[idx] = approach.copy(id = failed[idx].id)
                failedFlow.value = failed.toList()
                failed[idx].id
            } else {
                val id = nextFailId++
                failed.add(approach.copy(id = id))
                failedFlow.value = failed.toList()
                id
            }
        }

        override suspend fun recordApproachAvoided(id: Long) {
            val idx = failed.indexOfFirst { it.id == id }
            if (idx >= 0) {
                failed[idx] = failed[idx].copy(timesAvoided = failed[idx].timesAvoided + 1)
                failedFlow.value = failed.toList()
            }
        }

        override suspend fun clearFailedApproaches() {
            failed.clear()
            failedFlow.value = emptyList()
        }

        override fun observeReceipts(): Flow<List<ProvenanceReceiptEntity>> = receiptsFlow
        override suspend fun getReceiptById(id: Long): ProvenanceReceiptEntity? = receipts.firstOrNull { it.id == id }
        override suspend fun insertReceipt(receipt: ProvenanceReceiptEntity): Long {
            val id = nextRcptId++
            receipts.add(receipt.copy(id = id))
            receiptsFlow.value = receipts.toList()
            return id
        }

        override suspend fun markReceiptReverted(id: Long) {
            val idx = receipts.indexOfFirst { it.id == id }
            if (idx >= 0) {
                receipts[idx] = receipts[idx].copy(reverted = true)
                receiptsFlow.value = receipts.toList()
            }
        }

        override fun observeCheckpoints(): Flow<List<RepairCheckpointEntity>> = checkpointsFlow
        override suspend fun getCheckpoint(assignmentId: String): RepairCheckpointEntity? = checkpoints[assignmentId]
        override suspend fun saveCheckpoint(checkpoint: RepairCheckpointEntity) {
            checkpoints[checkpoint.assignmentId] = checkpoint
            checkpointsFlow.value = checkpoints.values.toList()
        }

        override suspend fun deleteCheckpoint(assignmentId: String) {
            checkpoints.remove(assignmentId)
            checkpointsFlow.value = checkpoints.values.toList()
        }

        override fun observeExecutionRuns(): Flow<List<ExecutionRunEntity>> = runsFlow
        override suspend fun insertRun(run: ExecutionRunEntity): Long {
            runs.add(run)
            runsFlow.value = runs.toList()
            return runs.size.toLong()
        }

        override suspend fun clearRunHistory() {
            runs.clear()
            runsFlow.value = emptyList()
        }
    }

    @Test
    fun `all 8 acceptance proofs pass autonomously without any LLM`() = runTest {
        val tempDir = Files.createTempDirectory("automind_8_proofs").toFile()
        val repo = AutoMindRepository(FakeAutoMindDao())
        val runner = AcceptanceProofRunner(tempDir, repo)

        val proofs = runner.runAll()
        assertEquals(8, proofs.size)
        proofs.forEach { p ->
            assertTrue("Acceptance proof '${p.title}' failed: ${p.evidenceSummary}", p.passed)
        }
    }

    @Test
    fun `reversible provenance receipt restores exact pre-patch source`() = runTest {
        val tempDir = Files.createTempDirectory("automind_revert_test").toFile()
        val store = WorkspaceStore(tempDir)
        val dao = FakeAutoMindDao()
        val repo = AutoMindRepository(dao)
        val engine = AutoMindEngine(store, repo)
        val spec = BuiltInAssignments.byId(BuiltInAssignments.WORDCOUNT_ID)

        val before = store.readWorkspaceFiles(spec.id)[spec.targetFile]!!
        val run = engine.runClosedRepairLoop(spec, stepDelayMs = 0L)
        assertTrue(run.verified)
        val firstReceiptId = run.iterations.first().receiptId!!

        // Revert first receipt -> restores exact original broken source
        assertTrue(engine.revertReceipt(firstReceiptId))
        val afterRevert = store.readWorkspaceFiles(spec.id)[spec.targetFile]!!
        assertEquals(before, afterRevert)
        val suite = PyEvaluator(store.readWorkspaceFiles(spec.id)).runTestSuite(spec.testFile)
        assertFalse(suite.allPassed)
    }

    @Test
    fun `recovers from injected missing colon syntax error and verifies swarm check`() = runTest {
        val tempDir = Files.createTempDirectory("automind_syntax_swarm_test").toFile()
        val store = WorkspaceStore(tempDir)
        val repo = AutoMindRepository(FakeAutoMindDao())
        val engine = AutoMindEngine(store, repo)
        val spec = BuiltInAssignments.byId(BuiltInAssignments.WORDCOUNT_ID)

        val broken = store.readWorkspaceFiles(spec.id)[spec.targetFile]!!
            .replace("def count_words(text):", "def count_words(text)")
        store.writeFile(spec.id, spec.targetFile, broken)

        val result = engine.runClosedRepairLoop(spec, stepDelayMs = 0L)
        assertTrue("Expected syntax+semantic recovery: ${result.auditReport}", result.verified)
        assertEquals(3, result.finalTestSuite.passedCount)

        val swarm = engine.verifyWorkspacesInParallel(BuiltInAssignments.all)
        assertEquals(BuiltInAssignments.all.size, swarm.size)
        assertTrue(swarm[BuiltInAssignments.WORDCOUNT_ID]!!.allPassed)
    }
}
