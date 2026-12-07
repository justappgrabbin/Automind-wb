package com.example

import com.example.agent.AutoMindEngine
import com.example.agent.BuiltInAssignments
import com.example.data.AutoMindDao
import com.example.data.AutoMindRepository
import com.example.data.ExecutionRunEntity
import com.example.data.LearnedSolutionEntity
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
        private var nextId = 1L
        private val solutions = mutableListOf<LearnedSolutionEntity>()
        private val runs = mutableListOf<ExecutionRunEntity>()
        private val solutionsFlow = MutableStateFlow<List<LearnedSolutionEntity>>(emptyList())
        private val runsFlow = MutableStateFlow<List<ExecutionRunEntity>>(emptyList())

        override fun observeLearnedSolutions(): Flow<List<LearnedSolutionEntity>> = solutionsFlow
        override suspend fun getAllLearnedSolutions(): List<LearnedSolutionEntity> = solutions.toList()
        override suspend fun findBySignature(signature: String): LearnedSolutionEntity? =
            solutions.firstOrNull { it.faultSignature == signature }

        override suspend fun upsertSolution(solution: LearnedSolutionEntity): Long {
            val idx = solutions.indexOfFirst { it.faultSignature == solution.faultSignature }
            return if (idx >= 0) {
                solutions[idx] = solution
                solutionsFlow.value = solutions.toList()
                solution.id
            } else {
                val id = nextId++
                solutions.add(solution.copy(id = id))
                solutionsFlow.value = solutions.toList()
                id
            }
        }

        override suspend fun recordReuse(id: Long, now: Long) {
            val idx = solutions.indexOfFirst { it.id == id }
            if (idx >= 0) {
                val cur = solutions[idx]
                solutions[idx] = cur.copy(timesReused = cur.timesReused + 1, lastUsedAt = now)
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
    fun `wordcount assignment repairs all 3 tests autonomously and reuses learned solutions`() = runTest {
        val tempDir = Files.createTempDirectory("automind_wc_test").toFile()
        val store = WorkspaceStore(tempDir)
        val repo = AutoMindRepository(FakeAutoMindDao())
        val engine = AutoMindEngine(store, repo)
        val spec = BuiltInAssignments.byId(BuiltInAssignments.WORDCOUNT_ID)

        // Confirm baseline is genuinely broken (0/3)
        val baseline = PyEvaluator(store.readWorkspaceFiles(spec.id)).runTestSuite(spec.testFile)
        assertFalse(baseline.allPassed)
        assertEquals(3, baseline.totalCount)
        assertEquals(0, baseline.passedCount)

        // Run 1: closed-loop autonomous repair without an LLM
        val firstRun = engine.runClosedRepairLoop(spec, stepDelayMs = 0L)
        assertTrue("Expected wordcount.py to verify 3/3 tests, got: ${firstRun.auditReport}", firstRun.verified)
        assertEquals(3, firstRun.finalTestSuite.passedCount)
        assertEquals(2, firstRun.iterations.size)
        assertEquals(2, firstRun.newlyLearnedCount)
        assertEquals(0, firstRun.reusedLearnedCount)

        // Reset workspace back to broken state and verify learned memory reuse!
        store.resetWorkspace(spec.id)
        val secondRun = engine.runClosedRepairLoop(spec, stepDelayMs = 0L)
        assertTrue(secondRun.verified)
        assertEquals(3, secondRun.finalTestSuite.passedCount)
        assertEquals(2, secondRun.reusedLearnedCount)
        assertEquals(0, secondRun.newlyLearnedCount)
    }

    @Test
    fun `self-repair planner assignment fixes its own loop guard and ranker`() = runTest {
        val tempDir = Files.createTempDirectory("automind_self_test").toFile()
        val store = WorkspaceStore(tempDir)
        val repo = AutoMindRepository(FakeAutoMindDao())
        val engine = AutoMindEngine(store, repo)
        val spec = BuiltInAssignments.byId(BuiltInAssignments.SELF_PLANNER_ID)

        val baseline = PyEvaluator(store.readWorkspaceFiles(spec.id)).runTestSuite(spec.testFile)
        assertFalse(baseline.allPassed)

        val result = engine.runClosedRepairLoop(spec, stepDelayMs = 0L)
        assertTrue("Expected automind_planner.py self-repair to verify 3/3: ${result.auditReport}", result.verified)
        assertEquals(3, result.finalTestSuite.passedCount)
    }

    @Test
    fun `calc parser assignment fixes division by zero and tax operator`() = runTest {
        val tempDir = Files.createTempDirectory("automind_calc_test").toFile()
        val store = WorkspaceStore(tempDir)
        val repo = AutoMindRepository(FakeAutoMindDao())
        val engine = AutoMindEngine(store, repo)
        val spec = BuiltInAssignments.byId(BuiltInAssignments.CALC_PARSER_ID)

        val result = engine.runClosedRepairLoop(spec, stepDelayMs = 0L)
        assertTrue("Expected calc_parser.py to verify 3/3: ${result.auditReport}", result.verified)
        assertEquals(3, result.finalTestSuite.passedCount)
    }

    @Test
    fun `recovers from injected missing colon syntax error`() = runTest {
        val tempDir = Files.createTempDirectory("automind_syntax_test").toFile()
        val store = WorkspaceStore(tempDir)
        val repo = AutoMindRepository(FakeAutoMindDao())
        val engine = AutoMindEngine(store, repo)
        val spec = BuiltInAssignments.byId(BuiltInAssignments.WORDCOUNT_ID)

        // Inject a syntax error (drop colon on count_words)
        val broken = store.readWorkspaceFiles(spec.id)[spec.targetFile]!!
            .replace("def count_words(text):", "def count_words(text)")
        store.writeFile(spec.id, spec.targetFile, broken)

        val result = engine.runClosedRepairLoop(spec, stepDelayMs = 0L)
        assertTrue("Expected recovery from syntax error + semantic bugs: ${result.auditReport}", result.verified)
        assertEquals(3, result.finalTestSuite.passedCount)
    }
}
