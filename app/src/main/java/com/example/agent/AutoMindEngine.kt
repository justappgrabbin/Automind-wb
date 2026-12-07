package com.example.agent

import com.example.data.AutoMindRepository
import com.example.data.ExecutionRunEntity
import com.example.data.ProvenanceReceiptEntity
import com.example.data.RepairCheckpointEntity
import com.example.data.WorkspaceStore
import com.example.runtime.PyEvaluator
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

class AutoMindEngine(
    private val workspaceStore: WorkspaceStore,
    private val repository: AutoMindRepository,
    private val analyzer: DependencyAnalyzer = DependencyAnalyzer(),
    private val repairEngine: RepairEngine = RepairEngine()
) {
    companion object {
        const val LLM_ENABLED: Boolean = false
    }

    suspend fun runClosedRepairLoop(
        assignment: AssignmentSpec,
        maxIterations: Int = 5,
        stepDelayMs: Long = 140L,
        stopAfterIteration: Int? = null,
        resumeFromCheckpoint: Boolean = true,
        onStageUpdate: (Map<CapabilityStage, StageStatus>, String) -> Unit = { _, _ -> }
    ): AgentRunResult {
        val totalStart = System.currentTimeMillis()
        val rt = Runtime.getRuntime()
        val heapBefore = rt.totalMemory() - rt.freeMemory()
        val stageStatuses = CapabilityStage.entries.associateWith { StageStatus.IDLE }.toMutableMap()

        fun emit(stage: CapabilityStage, status: StageStatus, message: String) {
            stageStatuses[stage] = status
            onStageUpdate(stageStatuses.toMap(), message)
        }

        // Check for an existing recovery checkpoint
        val existingCheckpoint = if (resumeFromCheckpoint) repository.getCheckpoint(assignment.id) else null
        var resumedFromCheckpoint = false

        // 1. READ
        emit(CapabilityStage.READ, StageStatus.RUNNING, "Reading workspace files for ${assignment.title}...")
        val workspaceFiles = workspaceStore.readWorkspaceFiles(assignment.id).toMutableMap()
        if (existingCheckpoint != null && workspaceFiles[existingCheckpoint.targetFile] != existingCheckpoint.snapshotSource) {
            workspaceFiles[existingCheckpoint.targetFile] = existingCheckpoint.snapshotSource
            workspaceStore.writeFile(assignment.id, existingCheckpoint.targetFile, existingCheckpoint.snapshotSource)
        }
        if (existingCheckpoint != null) {
            resumedFromCheckpoint = true
        }
        val initialTargetSource = workspaceFiles[assignment.targetFile] ?: ""
        delay(stepDelayMs)
        emit(
            CapabilityStage.READ,
            StageStatus.PASSED,
            if (resumedFromCheckpoint) {
                "Resumed checkpoint at iter ${existingCheckpoint!!.completedIterations} (${existingCheckpoint.passedTests}/${existingCheckpoint.totalTests} verified)"
            } else {
                "Loaded ${workspaceFiles.size} files from disk"
            }
        )

        // 2. UNDERSTAND
        emit(CapabilityStage.UNDERSTAND, StageStatus.RUNNING, "Parsing AST & mapping dependencies...")
        val understanding = analyzer.analyze(workspaceFiles)
        delay(stepDelayMs)
        emit(
            CapabilityStage.UNDERSTAND,
            StageStatus.PASSED,
            "Mapped ${understanding.functions.size} functions & ${understanding.inferredRequirements.size} requirements"
        )

        // Initial Execute + Verify baseline
        emit(CapabilityStage.EXECUTE, StageStatus.RUNNING, "Executing baseline test suite (${assignment.testFile})...")
        var currentSuite = PyEvaluator(workspaceFiles).runTestSuite(assignment.testFile)
        var totalSteps = currentSuite.totalStepsExecuted
        var totalOps = 1
        delay(stepDelayMs)
        emit(CapabilityStage.EXECUTE, StageStatus.PASSED, "Baseline complete: ${currentSuite.passedCount}/${currentSuite.totalCount} passed")

        val iterations = mutableListOf<LoopIterationRecord>()
        var newlyLearned = 0
        var reusedLearned = 0
        var highestLevel = LearningLevel.L1_RECALL
        var iteration = existingCheckpoint?.completedIterations ?: 0
        var pausedAtCheckpoint = false

        if (currentSuite.allPassed) {
            repository.clearCheckpoint(assignment.id)
            emit(CapabilityStage.DIAGNOSE, StageStatus.PASSED, "No defects detected")
            emit(CapabilityStage.COMPOSE, StageStatus.PASSED, "No patch required")
            emit(CapabilityStage.VERIFY, StageStatus.PASSED, "All ${currentSuite.totalCount}/${currentSuite.totalCount} tests already passing")
            emit(CapabilityStage.CORRECT, StageStatus.PASSED, "0 correction cycles needed")
            emit(CapabilityStage.LEARN, StageStatus.PASSED, "Knowledge base up to date")
        } else {
            var localIterations = 0
            while (!currentSuite.allPassed && iteration < maxIterations) {
                iteration++
                localIterations++
                val iterStart = System.currentTimeMillis()
                val beforeSuite = currentSuite

                if (iteration > 1) {
                    emit(
                        CapabilityStage.CORRECT,
                        StageStatus.RETRYING,
                        "Iteration $iteration: adapting from remaining failure telemetry"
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

                // 4. COMPOSE (L1 Recall -> L2 Recognition -> L3 Generalization -> L4 Composition -> L5 Self-Extension)
                emit(CapabilityStage.COMPOSE, StageStatus.RUNNING, "Querying L1-L5 knowledge base & composing repair...")
                val learnedSolutions = repository.getAllSolutions()
                val failedApproaches = repository.getFailedApproaches(diagnosis.faultSignature)
                val avoidedIds = mutableListOf<Long>()
                val newlyFailed = mutableListOf<Pair<String, String>>()

                val patch = repairEngine.composePatch(
                    assignmentTitle = assignment.title,
                    workspaceFiles = workspaceFiles,
                    testFile = assignment.testFile,
                    diagnosis = diagnosis,
                    learnedSolutions = learnedSolutions,
                    failedApproaches = failedApproaches,
                    currentTestSuite = beforeSuite,
                    onAvoidedFailedApproach = { avoidedIds.add(it) },
                    onStrategyFailed = { key, reason -> newlyFailed.add(key to reason) }
                )

                avoidedIds.forEach { repository.recordAvoidedFailedApproach(it) }
                newlyFailed.forEach { (key, reason) ->
                    repository.recordFailedApproach(
                        faultSignature = diagnosis.faultSignature,
                        strategyKey = key,
                        conditionSummary = "${diagnosis.category} on ${assignment.title}",
                        failureReason = reason
                    )
                }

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
                            operationsEvaluated = 1,
                            stepsExecuted = 0,
                            outcome = "No candidate patch improved test suite"
                        )
                    )
                    break
                }

                totalOps += patch.operationsEvaluated
                if (patch.learningLevel.level > highestLevel.level) highestLevel = patch.learningLevel

                emit(CapabilityStage.COMPOSE, StageStatus.PASSED, "[${patch.learningLevel.label}] ${patch.description}")

                // Write candidate patch to disk with backup for rollback
                val backup = workspaceFiles[patch.targetFile] ?: ""
                workspaceFiles[patch.targetFile] = patch.afterSource
                workspaceStore.writeFile(assignment.id, patch.targetFile, patch.afterSource)

                // 5. EXECUTE
                emit(CapabilityStage.EXECUTE, StageStatus.RUNNING, "Running ${assignment.testFile} in isolated sandbox...")
                val afterSuite = PyEvaluator(workspaceFiles).runTestSuite(assignment.testFile)
                totalSteps += afterSuite.totalStepsExecuted
                delay(stepDelayMs)
                emit(CapabilityStage.EXECUTE, StageStatus.PASSED, "Executed ${afterSuite.totalStepsExecuted} ops (${afterSuite.totalDurationMs}ms)")

                // 6. VERIFY
                emit(CapabilityStage.VERIFY, StageStatus.RUNNING, "Verifying syntax & assertions...")
                val improved = afterSuite.syntaxError == null && (
                    beforeSuite.syntaxError != null ||
                        afterSuite.passedCount > beforeSuite.passedCount ||
                        afterSuite.allPassed
                    )

                if (!improved) {
                    workspaceFiles[patch.targetFile] = backup
                    workspaceStore.writeFile(assignment.id, patch.targetFile, backup)
                    repository.recordFailedApproach(
                        faultSignature = diagnosis.faultSignature,
                        strategyKey = patch.strategyKey.ifBlank { patch.category },
                        conditionSummary = "Verification gate failed on ${assignment.title}",
                        failureReason = "Patch caused regression or zero test improvement"
                    )
                    emit(CapabilityStage.VERIFY, StageStatus.FAILED, "Patch failed verification — rolled back")
                    iterations.add(
                        LoopIterationRecord(
                            iteration = iteration,
                            testsBefore = beforeSuite,
                            diagnosis = diagnosis,
                            patch = patch,
                            testsAfter = afterSuite,
                            durationMs = (System.currentTimeMillis() - iterStart).coerceAtLeast(1),
                            operationsEvaluated = patch.operationsEvaluated,
                            stepsExecuted = afterSuite.totalStepsExecuted,
                            outcome = "Rolled back (verification gate)"
                        )
                    )
                    break
                }

                currentSuite = afterSuite

                // Emit cryptographically hashed Provenance Receipt (Accountability & Reversible Rollback)
                val receiptId = repository.insertReceipt(
                    ProvenanceReceiptEntity(
                        assignmentId = assignment.id,
                        targetFile = patch.targetFile,
                        summary = patch.description,
                        learningLevel = patch.learningLevel.level,
                        beforeHash = ProvenanceHash.sha256Short(backup),
                        afterHash = ProvenanceHash.sha256Short(patch.afterSource),
                        beforeSource = backup,
                        afterSource = patch.afterSource,
                        operationsCount = patch.operationsEvaluated,
                        stepsExecuted = afterSuite.totalStepsExecuted
                    )
                )

                // 8. LEARN (Retain rules L1-L3, or promote verified L4 Composition to L5 Self-Extension!)
                emit(CapabilityStage.LEARN, StageStatus.RUNNING, "Updating L1-L5 knowledge base...")
                var effectiveLevel = patch.learningLevel
                if (patch.fromLearnedMemory && patch.learnedRuleId != null) {
                    repository.recordSolutionReuse(patch.learnedRuleId, patch.learningLevel.level)
                    reusedLearned++
                } else {
                    // Promote verified Level 4 composition to Level 5 Self-Extension!
                    val promotedLevel = if (patch.learningLevel == LearningLevel.L4_COMPOSITION && !patch.primitivePipeline.isNullOrBlank()) {
                        effectiveLevel = LearningLevel.L5_SELF_EXTENSION
                        LearningLevel.L5_SELF_EXTENSION
                    } else {
                        patch.learningLevel
                    }
                    if (promotedLevel.level > highestLevel.level) highestLevel = promotedLevel

                    val inserted = repository.saveOrUpdateSolution(
                        faultSignature = patch.faultSignature,
                        category = patch.category,
                        title = if (promotedLevel == LearningLevel.L5_SELF_EXTENSION) {
                            "Self-Extended Capability: ${patch.primitivePipeline}"
                        } else {
                            patch.description
                        },
                        learningLevel = promotedLevel.level,
                        relationDescription = patch.relationDescription,
                        primitivePipeline = patch.primitivePipeline,
                        patternRegex = patch.patternRegex,
                        replacementCode = patch.replacementCode,
                        requiredImport = patch.requiredImport,
                        verifiedOnAssignment = assignment.title
                    )
                    if (inserted) newlyLearned++
                }

                val outcome = if (afterSuite.allPassed) {
                    "VERIFIED [${effectiveLevel.label}] (${afterSuite.passedCount}/${afterSuite.totalCount} passed)"
                } else {
                    "Progress (${afterSuite.passedCount}/${afterSuite.totalCount} passed) — looping to Correct"
                }

                iterations.add(
                    LoopIterationRecord(
                        iteration = iteration,
                        testsBefore = beforeSuite,
                        diagnosis = diagnosis,
                        patch = patch.copy(learningLevel = effectiveLevel),
                        testsAfter = afterSuite,
                        durationMs = (System.currentTimeMillis() - iterStart).coerceAtLeast(1),
                        operationsEvaluated = patch.operationsEvaluated,
                        stepsExecuted = afterSuite.totalStepsExecuted,
                        receiptId = receiptId,
                        outcome = outcome
                    )
                )

                if (afterSuite.allPassed) {
                    repository.clearCheckpoint(assignment.id)
                    emit(CapabilityStage.VERIFY, StageStatus.PASSED, "Verified: ${afterSuite.passedCount}/${afterSuite.totalCount} passed")
                    emit(CapabilityStage.CORRECT, StageStatus.PASSED, "Converged at iteration $iteration")
                    emit(CapabilityStage.LEARN, StageStatus.PASSED, "Highest ${highestLevel.label} · +$newlyLearned new · $reusedLearned reused")
                } else {
                    // Save incremental crash-recovery checkpoint after every verified partial iteration!
                    repository.saveCheckpoint(
                        RepairCheckpointEntity(
                            assignmentId = assignment.id,
                            targetFile = patch.targetFile,
                            completedIterations = iteration,
                            passedTests = afterSuite.passedCount,
                            totalTests = afterSuite.totalCount,
                            snapshotSource = patch.afterSource,
                            reason = "Verified iteration $iteration (${afterSuite.passedCount}/${afterSuite.totalCount})"
                        )
                    )
                    emit(CapabilityStage.VERIFY, StageStatus.RETRYING, "${afterSuite.passedCount}/${afterSuite.totalCount} passing — checkpoint saved")
                    if (stopAfterIteration != null && localIterations >= stopAfterIteration) {
                        pausedAtCheckpoint = true
                        emit(CapabilityStage.CORRECT, StageStatus.RETRYING, "Paused cleanly at checkpoint (iter $iteration)")
                        break
                    }
                }
            }
        }

        // 9. DELIVER
        val finalTargetSource = workspaceFiles[assignment.targetFile] ?: ""
        val deliveredDiff = SimpleDiff.compute(initialTargetSource, finalTargetSource)
        val totalDuration = (System.currentTimeMillis() - totalStart).coerceAtLeast(1)
        val heapAfter = rt.totalMemory() - rt.freeMemory()
        val heapDeltaKb = ((heapAfter - heapBefore) / 1024L).coerceAtLeast(0L)
        val verified = currentSuite.allPassed

        when {
            verified -> emit(CapabilityStage.DELIVER, StageStatus.PASSED, "Delivered verified repair + SHA-256 receipt")
            pausedAtCheckpoint -> emit(CapabilityStage.DELIVER, StageStatus.RETRYING, "Checkpoint saved — ready to resume")
            else -> {
                emit(CapabilityStage.VERIFY, StageStatus.FAILED, "${currentSuite.passedCount}/${currentSuite.totalCount} passing")
                emit(CapabilityStage.DELIVER, StageStatus.FAILED, "Verification gate blocked delivery")
            }
        }

        val auditReport = buildAuditReport(
            assignment, verified, pausedAtCheckpoint, resumedFromCheckpoint,
            iterations, currentSuite, newlyLearned, reusedLearned, highestLevel, totalOps, totalSteps, totalDuration
        )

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
                highestLearningLevel = highestLevel.level,
                operationsCount = totalOps,
                stepsExecuted = totalSteps,
                durationMs = totalDuration,
                summary = when {
                    verified -> "Verified ${currentSuite.passedCount}/${currentSuite.totalCount} (${highestLevel.label}) in $totalOps ops"
                    pausedAtCheckpoint -> "Checkpointed at ${currentSuite.passedCount}/${currentSuite.totalCount} after iter $iteration"
                    else -> "Halted at ${currentSuite.passedCount}/${currentSuite.totalCount} passing"
                }
            )
        )

        return AgentRunResult(
            assignmentId = assignment.id,
            verified = verified,
            pausedAtCheckpoint = pausedAtCheckpoint,
            resumedFromCheckpoint = resumedFromCheckpoint,
            iterations = iterations,
            understanding = analyzer.analyze(workspaceFiles),
            finalTestSuite = currentSuite,
            deliveredDiff = deliveredDiff,
            newlyLearnedCount = newlyLearned,
            reusedLearnedCount = reusedLearned,
            highestLearningLevel = highestLevel,
            totalOperations = totalOps,
            totalStepsExecuted = totalSteps,
            heapDeltaKb = heapDeltaKb,
            stageStatuses = stageStatuses.toMap(),
            totalDurationMs = totalDuration,
            auditReport = auditReport
        )
    }

    /**
     * Self-build in an isolated workspace clone without mutating the live assignment until verified.
     */
    suspend fun runIsolatedSelfBuild(
        selfAssignment: AssignmentSpec = BuiltInAssignments.byId(BuiltInAssignments.SELF_PLANNER_ID)
    ): Pair<AgentRunResult, Boolean> {
        val liveBefore = workspaceStore.readWorkspaceFiles(selfAssignment.id)
        val cloneId = "_isolated_self_build_${System.currentTimeMillis() % 100000}"
        val cloneSpec = selfAssignment.copy(id = cloneId, title = "${selfAssignment.title} (isolated clone)")
        selfAssignment.initialFiles.forEach { (name, content) ->
            workspaceStore.writeFile(cloneId, name, content)
        }
        val result = runClosedRepairLoop(cloneSpec, stepDelayMs = 0L, resumeFromCheckpoint = false)
        val liveAfter = workspaceStore.readWorkspaceFiles(selfAssignment.id)
        val liveUntouched = liveBefore == liveAfter
        workspaceStore.workspaceDir(cloneId).deleteRecursively()
        return result to liveUntouched
    }

    /**
     * Collaboration / Swarm: runs independent workspace verification workers concurrently and reconciles results.
     */
    suspend fun verifyWorkspacesInParallel(specs: List<AssignmentSpec>): Map<String, com.example.runtime.TestSuiteResult> =
        coroutineScope {
            specs.map { spec ->
                async {
                    val files = workspaceStore.readWorkspaceFiles(spec.id)
                    spec.id to PyEvaluator(files).runTestSuite(spec.testFile)
                }
            }.awaitAll().toMap()
        }

    suspend fun revertReceipt(receiptId: Long): Boolean {
        val receipt = repository.getReceipt(receiptId) ?: return false
        workspaceStore.writeFile(receipt.assignmentId, receipt.targetFile, receipt.beforeSource)
        repository.markReceiptReverted(receiptId)
        return true
    }

    private fun buildAuditReport(
        assignment: AssignmentSpec,
        verified: Boolean,
        paused: Boolean,
        resumed: Boolean,
        iterations: List<LoopIterationRecord>,
        suite: com.example.runtime.TestSuiteResult,
        newlyLearned: Int,
        reusedLearned: Int,
        highestLevel: LearningLevel,
        totalOps: Int,
        totalSteps: Int,
        durationMs: Long
    ): String = buildString {
        appendLine("AUTOMIND PROVENANCE & VERIFICATION RECEIPT")
        appendLine("Assignment: ${assignment.title} (${assignment.id})")
        appendLine("LLM Disabled Invariant: ${!LLM_ENABLED}")
        appendLine("Status: ${when { verified -> "VERIFIED PASS"; paused -> "CHECKPOINT PAUSED"; else -> "UNVERIFIED / BLOCKED" }}")
        if (resumed) appendLine("Recovery: Resumed from persisted checkpoint without re-running prior iterations")
        appendLine("Tests: ${suite.passedCount}/${suite.totalCount} | Ops: $totalOps | Steps: $totalSteps | Time: ${durationMs}ms")
        appendLine("Learning: ${highestLevel.label} | Reused: $reusedLearned | Newly Learned: $newlyLearned")
        iterations.forEach { rec ->
            appendLine("  [Iter ${rec.iteration}] ${rec.diagnosis?.category ?: "NONE"} -> ${rec.patch?.description ?: "none"} (ops=${rec.operationsEvaluated}) => ${rec.outcome}")
        }
    }
}
