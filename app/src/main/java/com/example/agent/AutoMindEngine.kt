package com.example.agent

import com.example.data.AutoMindRepository
import com.example.data.ExecutionRunEntity
import com.example.data.WorkspaceStore
import com.example.runtime.PyEvaluator
import kotlinx.coroutines.delay

class AutoMindEngine(
    private val workspaceStore: WorkspaceStore,
    private val repository: AutoMindRepository,
    private val analyzer: DependencyAnalyzer = DependencyAnalyzer(),
    private val repairEngine: RepairEngine = RepairEngine()
) {
    suspend fun runClosedRepairLoop(
        assignment: AssignmentSpec,
        maxIterations: Int = 5,
        stepDelayMs: Long = 160L,
        onStageUpdate: (Map<CapabilityStage, StageStatus>, String) -> Unit = { _, _ -> }
    ): AgentRunResult {
        val totalStart = System.currentTimeMillis()
        val stageStatuses = CapabilityStage.entries.associateWith { StageStatus.IDLE }.toMutableMap()

        fun emit(stage: CapabilityStage, status: StageStatus, message: String) {
            stageStatuses[stage] = status
            onStageUpdate(stageStatuses.toMap(), message)
        }

        // 1. READ: Inspect live workspace files on disk
        emit(CapabilityStage.READ, StageStatus.RUNNING, "Reading workspace files for ${assignment.title}...")
        var workspaceFiles = workspaceStore.readWorkspaceFiles(assignment.id).toMutableMap()
        val initialTargetSource = workspaceFiles[assignment.targetFile] ?: ""
        delay(stepDelayMs)
        emit(CapabilityStage.READ, StageStatus.PASSED, "Loaded ${workspaceFiles.size} files from disk")

        // 2. UNDERSTAND: Parse AST, symbols, imports, and test-to-target dependencies
        emit(CapabilityStage.UNDERSTAND, StageStatus.RUNNING, "Parsing AST & mapping dependencies...")
        val understanding = analyzer.analyze(workspaceFiles)
        delay(stepDelayMs)
        emit(
            CapabilityStage.UNDERSTAND,
            StageStatus.PASSED,
            "Mapped ${understanding.functions.size} functions & ${understanding.inferredRequirements.size} test requirements"
        )

        // Initial Execute + Verify baseline
        emit(CapabilityStage.EXECUTE, StageStatus.RUNNING, "Executing baseline test suite (${assignment.testFile})...")
        var currentSuite = PyEvaluator(workspaceFiles).runTestSuite(assignment.testFile)
        delay(stepDelayMs)
        emit(CapabilityStage.EXECUTE, StageStatus.PASSED, "Baseline complete: ${currentSuite.passedCount}/${currentSuite.totalCount} passed")

        val iterations = mutableListOf<LoopIterationRecord>()
        var newlyLearned = 0
        var reusedLearned = 0
        var iteration = 0

        if (currentSuite.allPassed) {
            emit(CapabilityStage.DIAGNOSE, StageStatus.PASSED, "No defects detected")
            emit(CapabilityStage.COMPOSE, StageStatus.PASSED, "No patch required")
            emit(CapabilityStage.VERIFY, StageStatus.PASSED, "All ${currentSuite.totalCount}/${currentSuite.totalCount} tests already passing")
            emit(CapabilityStage.CORRECT, StageStatus.PASSED, "0 correction cycles needed")
            emit(CapabilityStage.LEARN, StageStatus.PASSED, "Knowledge base up to date")
        } else {
            // CLOSED EXECUTION & CORRECTION LOOP
            while (!currentSuite.allPassed && iteration < maxIterations) {
                iteration++
                val iterStart = System.currentTimeMillis()
                val beforeSuite = currentSuite

                if (iteration > 1) {
                    emit(
                        CapabilityStage.CORRECT,
                        StageStatus.RETRYING,
                        "Iteration $iteration: feeding remaining failure telemetry back into diagnosis"
                    )
                }

                // 3. DIAGNOSE
                emit(CapabilityStage.DIAGNOSE, StageStatus.RUNNING, "Iteration $iteration: diagnosing failing test...")
                val currentUnderstanding = analyzer.analyze(workspaceFiles)
                val diagnosis = repairEngine.diagnose(workspaceFiles, assignment.targetFile, currentUnderstanding, beforeSuite)
                delay(stepDelayMs)
                if (diagnosis == null) {
                    emit(CapabilityStage.DIAGNOSE, StageStatus.FAILED, "Unable to localize fault")
                    break
                }
                emit(CapabilityStage.DIAGNOSE, StageStatus.PASSED, "Diagnosed ${diagnosis.category} in ${diagnosis.targetFunction ?: diagnosis.targetFile}")

                // 4. COMPOSE (check Learned Memory first, then synthesize deterministic patch)
                emit(CapabilityStage.COMPOSE, StageStatus.RUNNING, "Querying learned memory & composing repair patch...")
                val learnedSolutions = repository.getAllSolutions()
                val patch = repairEngine.composePatch(
                    workspaceFiles = workspaceFiles,
                    testFile = assignment.testFile,
                    diagnosis = diagnosis,
                    learnedSolutions = learnedSolutions,
                    currentTestSuite = beforeSuite
                )
                delay(stepDelayMs)
                if (patch == null) {
                    emit(CapabilityStage.COMPOSE, StageStatus.FAILED, "No safe repair candidate found for ${diagnosis.category}")
                    iterations.add(
                        LoopIterationRecord(
                            iteration = iteration,
                            testsBefore = beforeSuite,
                            diagnosis = diagnosis,
                            patch = null,
                            testsAfter = beforeSuite,
                            durationMs = (System.currentTimeMillis() - iterStart).coerceAtLeast(1),
                            outcome = "No candidate patch improved test suite"
                        )
                    )
                    break
                }
                emit(
                    CapabilityStage.COMPOSE,
                    StageStatus.PASSED,
                    if (patch.fromLearnedMemory) "Recalled learned solution: ${patch.description}" else "Composed patch: ${patch.description}"
                )

                // Write candidate patch to real disk workspace with backup for rollback
                val backup = workspaceFiles[patch.targetFile] ?: ""
                workspaceFiles[patch.targetFile] = patch.afterSource
                workspaceStore.writeFile(assignment.id, patch.targetFile, patch.afterSource)

                // 5. EXECUTE
                emit(CapabilityStage.EXECUTE, StageStatus.RUNNING, "Running ${assignment.testFile} on patched workspace...")
                val afterSuite = PyEvaluator(workspaceFiles).runTestSuite(assignment.testFile)
                delay(stepDelayMs)
                emit(CapabilityStage.EXECUTE, StageStatus.PASSED, "Execution finished (${afterSuite.totalDurationMs}ms)")

                // 6. VERIFY
                emit(CapabilityStage.VERIFY, StageStatus.RUNNING, "Verifying syntax & assertions...")
                val improved = afterSuite.syntaxError == null && (
                    beforeSuite.syntaxError != null ||
                        afterSuite.passedCount > beforeSuite.passedCount ||
                        afterSuite.allPassed
                    )

                if (!improved) {
                    // Roll back broken patch!
                    workspaceFiles[patch.targetFile] = backup
                    workspaceStore.writeFile(assignment.id, patch.targetFile, backup)
                    emit(CapabilityStage.VERIFY, StageStatus.FAILED, "Patch failed verification — rolled back")
                    iterations.add(
                        LoopIterationRecord(
                            iteration = iteration,
                            testsBefore = beforeSuite,
                            diagnosis = diagnosis,
                            patch = patch,
                            testsAfter = afterSuite,
                            durationMs = (System.currentTimeMillis() - iterStart).coerceAtLeast(1),
                            outcome = "Rolled back (no improvement)"
                        )
                    )
                    break
                }

                currentSuite = afterSuite

                // 8. LEARN (retain or reinforce verified patch!)
                emit(CapabilityStage.LEARN, StageStatus.RUNNING, "Recording verified repair pattern...")
                if (patch.fromLearnedMemory && patch.learnedRuleId != null) {
                    repository.recordSolutionReuse(patch.learnedRuleId)
                    reusedLearned++
                } else {
                    val inserted = repository.saveOrUpdateSolution(
                        faultSignature = patch.faultSignature,
                        category = patch.category,
                        title = patch.description,
                        patternRegex = patch.patternRegex,
                        replacementCode = patch.replacementCode,
                        requiredImport = patch.requiredImport,
                        verifiedOnAssignment = assignment.title
                    )
                    if (inserted) newlyLearned++
                }

                val outcome = if (afterSuite.allPassed) {
                    "VERIFIED (${afterSuite.passedCount}/${afterSuite.totalCount} tests passed)"
                } else {
                    "Partial progress (${afterSuite.passedCount}/${afterSuite.totalCount} passed) — looping to Correct"
                }

                iterations.add(
                    LoopIterationRecord(
                        iteration = iteration,
                        testsBefore = beforeSuite,
                        diagnosis = diagnosis,
                        patch = patch,
                        testsAfter = afterSuite,
                        durationMs = (System.currentTimeMillis() - iterStart).coerceAtLeast(1),
                        outcome = outcome
                    )
                )

                if (afterSuite.allPassed) {
                    emit(CapabilityStage.VERIFY, StageStatus.PASSED, "Verified: ${afterSuite.passedCount}/${afterSuite.totalCount} tests passed")
                    emit(CapabilityStage.CORRECT, StageStatus.PASSED, "Converged in $iteration iteration(s)")
                    emit(CapabilityStage.LEARN, StageStatus.PASSED, "Learned $newlyLearned new · Reused $reusedLearned rule(s)")
                } else {
                    emit(CapabilityStage.VERIFY, StageStatus.RETRYING, "${afterSuite.passedCount}/${afterSuite.totalCount} passing — continuing loop")
                }
            }
        }

        // 9. DELIVER
        val finalTargetSource = workspaceFiles[assignment.targetFile] ?: ""
        val deliveredDiff = SimpleDiff.compute(initialTargetSource, finalTargetSource)
        val totalDuration = (System.currentTimeMillis() - totalStart).coerceAtLeast(1)
        val verified = currentSuite.allPassed

        if (verified) {
            emit(CapabilityStage.DELIVER, StageStatus.PASSED, "Delivered verified repair for ${assignment.title}")
        } else {
            emit(CapabilityStage.VERIFY, StageStatus.FAILED, "${currentSuite.passedCount}/${currentSuite.totalCount} tests passing")
            emit(CapabilityStage.DELIVER, StageStatus.FAILED, "Verification gate blocked delivery")
        }

        val auditReport = buildAuditReport(assignment, verified, iterations, currentSuite, newlyLearned, reusedLearned, totalDuration)

        repository.recordExecutionRun(
            ExecutionRunEntity(
                assignmentId = assignment.id,
                assignmentTitle = assignment.title,
                verified = verified,
                iterationsUsed = iterations.size,
                testsPassed = currentSuite.passedCount,
                testsTotal = currentSuite.totalCount,
                reusedLearnedCount = reusedLearned,
                newlyLearnedCount = newlyLearned,
                durationMs = totalDuration,
                summary = if (verified) {
                    "Verified ${currentSuite.passedCount}/${currentSuite.totalCount} tests in ${iterations.size} iteration(s)"
                } else {
                    "Halted at ${currentSuite.passedCount}/${currentSuite.totalCount} passing tests"
                }
            )
        )

        return AgentRunResult(
            assignmentId = assignment.id,
            verified = verified,
            iterations = iterations,
            understanding = analyzer.analyze(workspaceFiles),
            finalTestSuite = currentSuite,
            deliveredDiff = deliveredDiff,
            newlyLearnedCount = newlyLearned,
            reusedLearnedCount = reusedLearned,
            stageStatuses = stageStatuses.toMap(),
            totalDurationMs = totalDuration,
            auditReport = auditReport
        )
    }

    private fun buildAuditReport(
        assignment: AssignmentSpec,
        verified: Boolean,
        iterations: List<LoopIterationRecord>,
        suite: com.example.runtime.TestSuiteResult,
        newlyLearned: Int,
        reusedLearned: Int,
        durationMs: Long
    ): String = buildString {
        appendLine("AUTOMIND VERIFICATION REPORT")
        appendLine("Assignment: ${assignment.title} (${assignment.id})")
        appendLine("Status: ${if (verified) "VERIFIED PASS" else "UNVERIFIED / BLOCKED"}")
        appendLine("Tests: ${suite.passedCount}/${suite.totalCount} passed in ${durationMs}ms")
        appendLine("Iterations: ${iterations.size} | Reused Rules: $reusedLearned | Newly Learned: $newlyLearned")
        appendLine("Engine: Deterministic Zero-LLM Closed-Loop Runtime")
        iterations.forEach { rec ->
            appendLine("  [Iter ${rec.iteration}] ${rec.diagnosis?.category ?: "NONE"} -> ${rec.patch?.description ?: "none"} => ${rec.outcome}")
        }
    }
}
