package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agent.AcceptanceProofResult
import com.example.agent.AcceptanceProofRunner
import com.example.agent.AgentRunResult
import com.example.agent.AssignmentSpec
import com.example.agent.AutoMindEngine
import com.example.agent.BuiltInAssignments
import com.example.agent.CapabilityStage
import com.example.agent.DependencyAnalyzer
import com.example.agent.DiffLine
import com.example.agent.SimpleDiff
import com.example.agent.StageStatus
import com.example.agent.WorkspaceUnderstanding
import com.example.data.AutoMindDatabase
import com.example.data.AutoMindRepository
import com.example.data.ExecutionRunEntity
import com.example.data.FailedApproachEntity
import com.example.data.LearnedSolutionEntity
import com.example.data.ProvenanceReceiptEntity
import com.example.data.RepairCheckpointEntity
import com.example.data.WorkspaceStore
import com.example.runtime.PyEvaluator
import com.example.runtime.TestSuiteResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class WorkbenchTab { LOOP, PROVE, WORKSPACE, CONSOLE, MEMORY }

data class ConsoleEntry(
    val id: Long,
    val command: String,
    val stdout: String,
    val stderr: String,
    val success: Boolean,
    val durationMs: Long
)

data class AutoMindUiState(
    val activeTab: WorkbenchTab = WorkbenchTab.LOOP,
    val assignments: List<AssignmentSpec> = BuiltInAssignments.all,
    val activeAssignment: AssignmentSpec = BuiltInAssignments.all.first(),
    val workspaceFiles: Map<String, String> = emptyMap(),
    val selectedFileName: String = "wordcount.py",
    val editorDraft: String = "",
    val hasUnsavedChanges: Boolean = false,
    val understanding: WorkspaceUnderstanding? = null,
    val currentTestSuite: TestSuiteResult? = null,
    val baselineDiff: List<DiffLine> = emptyList(),
    val isRunningLoop: Boolean = false,
    val liveStatusMessage: String = "Ready — self-cultivating zero-LLM engine initialized",
    val stageStatuses: Map<CapabilityStage, StageStatus> = CapabilityStage.entries.associateWith { StageStatus.IDLE },
    val lastRunResult: AgentRunResult? = null,
    val consoleEntries: List<ConsoleEntry> = emptyList(),
    val proofResults: List<AcceptanceProofResult> = emptyList(),
    val isRunningProofs: Boolean = false,
    val swarmSummary: String? = null,
    val showNewAssignmentDialog: Boolean = false,
    val toastMessage: String? = null
)

class AutoMindViewModel(application: Application) : AndroidViewModel(application) {
    private val workspaceStore = WorkspaceStore(application.filesDir)
    private val repository = AutoMindRepository(AutoMindDatabase.getInstance(application).dao())
    private val analyzer = DependencyAnalyzer()
    private val engine = AutoMindEngine(workspaceStore, repository, analyzer)
    private val proofRunner = AcceptanceProofRunner(application.filesDir, repository)

    private val _uiState = MutableStateFlow(AutoMindUiState())
    val uiState: StateFlow<AutoMindUiState> = _uiState.asStateFlow()

    val learnedSolutions: StateFlow<List<LearnedSolutionEntity>> = repository.learnedSolutions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val failedApproaches: StateFlow<List<FailedApproachEntity>> = repository.failedApproaches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val provenanceReceipts: StateFlow<List<ProvenanceReceiptEntity>> = repository.receipts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val checkpoints: StateFlow<List<RepairCheckpointEntity>> = repository.checkpoints
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val executionRuns: StateFlow<List<ExecutionRunEntity>> = repository.executionRuns
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        selectAssignment(BuiltInAssignments.WORDCOUNT_ID)
    }

    fun selectTab(tab: WorkbenchTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun setShowNewAssignmentDialog(show: Boolean) {
        _uiState.update { it.copy(showNewAssignmentDialog = show) }
    }

    fun selectAssignment(assignmentId: String) {
        viewModelScope.launch {
            val assignments = workspaceStore.listAssignments()
            val spec = workspaceStore.getAssignment(assignmentId)
            val files = withContext(Dispatchers.IO) { workspaceStore.readWorkspaceFiles(spec.id) }
            val understanding = withContext(Dispatchers.Default) { analyzer.analyze(files) }
            val suite = withContext(Dispatchers.Default) { PyEvaluator(files).runTestSuite(spec.testFile) }
            val initialSource = spec.initialFiles[spec.targetFile] ?: ""
            val currentSource = files[spec.targetFile] ?: ""
            val diff = SimpleDiff.compute(initialSource, currentSource)
            _uiState.update {
                it.copy(
                    assignments = assignments,
                    activeAssignment = spec,
                    workspaceFiles = files,
                    selectedFileName = spec.targetFile,
                    editorDraft = currentSource,
                    hasUnsavedChanges = false,
                    understanding = understanding,
                    currentTestSuite = suite,
                    baselineDiff = diff,
                    stageStatuses = CapabilityStage.entries.associateWith { StageStatus.IDLE },
                    lastRunResult = null,
                    liveStatusMessage = if (suite.allPassed) {
                        "Verified: ${suite.passedCount}/${suite.totalCount} tests passing"
                    } else if (suite.syntaxError != null) {
                        "SyntaxError detected — ready to run repair loop"
                    } else {
                        "${suite.passedCount}/${suite.totalCount} tests passing — ready for autonomous repair"
                    }
                )
            }
        }
    }

    fun runRepairLoop(stopAfterIteration: Int? = null) {
        val state = _uiState.value
        if (state.isRunningLoop) return
        val assignment = state.activeAssignment

        if (state.hasUnsavedChanges) {
            workspaceStore.writeFile(assignment.id, state.selectedFileName, state.editorDraft)
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunningLoop = true,
                    stageStatuses = CapabilityStage.entries.associateWith { StageStatus.IDLE },
                    liveStatusMessage = if (stopAfterIteration != null) {
                        "Stepping 1 repair iteration (checkpoint mode)..."
                    } else {
                        "Launching autonomous closed-loop repair..."
                    }
                )
            }

            val result = withContext(Dispatchers.Default) {
                engine.runClosedRepairLoop(
                    assignment = assignment,
                    maxIterations = 5,
                    stepDelayMs = 130L,
                    stopAfterIteration = stopAfterIteration,
                    resumeFromCheckpoint = true
                ) { stages, msg ->
                    _uiState.update { cur ->
                        cur.copy(stageStatuses = stages, liveStatusMessage = msg)
                    }
                }
            }

            val updatedFiles = withContext(Dispatchers.IO) { workspaceStore.readWorkspaceFiles(assignment.id) }
            val initialSource = assignment.initialFiles[assignment.targetFile] ?: ""
            val currentSource = updatedFiles[assignment.targetFile] ?: ""
            val currentSelected = _uiState.value.selectedFileName

            _uiState.update {
                it.copy(
                    isRunningLoop = false,
                    workspaceFiles = updatedFiles,
                    editorDraft = updatedFiles[currentSelected] ?: "",
                    hasUnsavedChanges = false,
                    understanding = result.understanding,
                    currentTestSuite = result.finalTestSuite,
                    baselineDiff = SimpleDiff.compute(initialSource, currentSource),
                    stageStatuses = result.stageStatuses,
                    lastRunResult = result,
                    liveStatusMessage = when {
                        result.verified -> "VERIFIED [${result.highestLearningLevel.label}]: ${result.finalTestSuite.passedCount}/${result.finalTestSuite.totalCount} in ${result.totalOperations} ops"
                        result.pausedAtCheckpoint -> "Checkpoint saved (${result.finalTestSuite.passedCount}/${result.finalTestSuite.totalCount}) — tap Run to resume"
                        else -> "Loop halted at ${result.finalTestSuite.passedCount}/${result.finalTestSuite.totalCount} passing"
                    },
                    consoleEntries = listOf(
                        ConsoleEntry(
                            id = System.currentTimeMillis(),
                            command = "automind repair ${assignment.title}${if (stopAfterIteration != null) " --step 1" else ""}",
                            stdout = result.auditReport,
                            stderr = if (result.verified || result.pausedAtCheckpoint) "" else "Verification gate blocked delivery",
                            success = result.verified || result.pausedAtCheckpoint,
                            durationMs = result.totalDurationMs
                        )
                    ) + it.consoleEntries
                )
            }
        }
    }

    fun runAllAcceptanceProofs() {
        if (_uiState.value.isRunningProofs) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningProofs = true, proofResults = emptyList()) }
            val collected = mutableListOf<AcceptanceProofResult>()
            withContext(Dispatchers.Default) {
                proofRunner.runAll { proof ->
                    collected.add(proof)
                    _uiState.update { it.copy(proofResults = collected.toList()) }
                }
            }
            val passedCount = collected.count { it.passed }
            _uiState.update {
                it.copy(
                    isRunningProofs = false,
                    toastMessage = "Acceptance Suite complete: $passedCount/${collected.size} proofs verified"
                )
            }
        }
    }

    fun runSingleProof(proofId: String) {
        if (_uiState.value.isRunningProofs) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningProofs = true) }
            val result = withContext(Dispatchers.Default) { proofRunner.runSingle(proofId) }
            _uiState.update { cur ->
                val updated = cur.proofResults.toMutableList()
                val idx = updated.indexOfFirst { it.id == result.id }
                if (idx >= 0) updated[idx] = result else updated.add(result)
                cur.copy(isRunningProofs = false, proofResults = updated)
            }
        }
    }

    fun runSwarmVerification() {
        viewModelScope.launch {
            val specs = workspaceStore.listAssignments()
            val start = System.currentTimeMillis()
            val results = withContext(Dispatchers.Default) {
                engine.verifyWorkspacesInParallel(specs)
            }
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1)
            val totalPassed = results.values.sumOf { it.passedCount }
            val totalTests = results.values.sumOf { it.totalCount }
            val verifiedMods = results.values.count { it.allPassed }
            val summary = "Swarm verified ${specs.size} workspaces concurrently in ${elapsed}ms: $verifiedMods/${specs.size} green ($totalPassed/$totalTests tests)"
            _uiState.update {
                it.copy(
                    swarmSummary = summary,
                    toastMessage = summary
                )
            }
        }
    }

    fun revertReceipt(receiptId: Long) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { engine.revertReceipt(receiptId) }
            if (ok) {
                selectAssignment(_uiState.value.activeAssignment.id)
                _uiState.update { it.copy(toastMessage = "Reverted change from receipt #$receiptId") }
            }
        }
    }

    fun runTestsOnly() {
        val state = _uiState.value
        if (state.isRunningLoop) return
        val assignment = state.activeAssignment

        viewModelScope.launch {
            if (state.hasUnsavedChanges) {
                withContext(Dispatchers.IO) {
                    workspaceStore.writeFile(assignment.id, state.selectedFileName, state.editorDraft)
                }
            }
            val files = withContext(Dispatchers.IO) { workspaceStore.readWorkspaceFiles(assignment.id) }
            val understanding = withContext(Dispatchers.Default) { analyzer.analyze(files) }
            val suite = withContext(Dispatchers.Default) { PyEvaluator(files).runTestSuite(assignment.testFile) }

            val report = buildString {
                if (suite.syntaxError != null) {
                    appendLine("SYNTAX ERROR: ${suite.syntaxError}")
                } else {
                    suite.tests.forEach { t ->
                        appendLine(if (t.passed) "PASS  ${t.name} (${t.durationMs}ms, ${t.stepsExecuted} steps)" else "FAIL  ${t.name}: ${t.errorMessage}")
                    }
                    appendLine("Summary: ${suite.passedCount}/${suite.totalCount} passed (${suite.totalStepsExecuted} VM steps)")
                }
            }

            _uiState.update {
                it.copy(
                    workspaceFiles = files,
                    hasUnsavedChanges = false,
                    understanding = understanding,
                    currentTestSuite = suite,
                    liveStatusMessage = if (suite.allPassed) {
                        "All ${suite.totalCount}/${suite.totalCount} tests passed (${suite.totalStepsExecuted} steps)"
                    } else if (suite.syntaxError != null) {
                        "SyntaxError in ${suite.syntaxErrorFile}:${suite.syntaxErrorLine}"
                    } else {
                        "${suite.passedCount}/${suite.totalCount} tests passed"
                    },
                    consoleEntries = listOf(
                        ConsoleEntry(
                            id = System.currentTimeMillis(),
                            command = assignment.entryCommand,
                            stdout = report,
                            stderr = suite.syntaxError ?: "",
                            success = suite.allPassed,
                            durationMs = suite.totalDurationMs
                        )
                    ) + it.consoleEntries
                )
            }
        }
    }

    fun resetActiveAssignment() {
        val assignment = _uiState.value.activeAssignment
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                workspaceStore.resetWorkspace(assignment.id)
                repository.clearCheckpoint(assignment.id)
            }
            selectAssignment(assignment.id)
            _uiState.update { it.copy(toastMessage = "Reset ${assignment.title} to broken baseline") }
        }
    }

    fun selectFile(fileName: String) {
        val content = _uiState.value.workspaceFiles[fileName] ?: ""
        _uiState.update {
            it.copy(selectedFileName = fileName, editorDraft = content, hasUnsavedChanges = false)
        }
    }

    fun updateEditorDraft(newText: String) {
        _uiState.update { it.copy(editorDraft = newText, hasUnsavedChanges = true) }
    }

    fun saveEditorFile() {
        val state = _uiState.value
        val assignment = state.activeAssignment
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                workspaceStore.writeFile(assignment.id, state.selectedFileName, state.editorDraft)
            }
            val files = withContext(Dispatchers.IO) { workspaceStore.readWorkspaceFiles(assignment.id) }
            val understanding = withContext(Dispatchers.Default) { analyzer.analyze(files) }
            val suite = withContext(Dispatchers.Default) { PyEvaluator(files).runTestSuite(assignment.testFile) }
            val initialSource = assignment.initialFiles[assignment.targetFile] ?: ""
            _uiState.update {
                it.copy(
                    workspaceFiles = files,
                    hasUnsavedChanges = false,
                    understanding = understanding,
                    currentTestSuite = suite,
                    baselineDiff = SimpleDiff.compute(initialSource, files[assignment.targetFile] ?: ""),
                    toastMessage = "Saved ${state.selectedFileName} (${suite.passedCount}/${suite.totalCount} tests passing)"
                )
            }
        }
    }

    fun injectFault(faultKind: String) {
        val state = _uiState.value
        val assignment = state.activeAssignment
        val target = assignment.targetFile
        val current = state.workspaceFiles[target] ?: return

        val broken = when (faultKind) {
            "missing_colon" -> current.replaceFirst(Regex("""(def [a-zA-Z0-9_]+\([^)]*\)):"""), "$1")
            "break_split" -> current.replace(".split()", ".split(\" \")")
            "invert_op" -> when {
                current.contains(" + ") -> current.replaceFirst(" + ", " - ")
                current.contains(" and ") -> current.replaceFirst(" and ", " or ")
                current.contains("reverse=True") -> current.replaceFirst("reverse=True", "reverse=False")
                else -> current.replaceFirst("return ", "# broken return\n    val_tmp = ")
            }
            else -> current
        }

        if (broken == current) {
            _uiState.update { it.copy(toastMessage = "Fault preset not applicable to current source") }
            return
        }

        viewModelScope.launch {
            withContext(Dispatchers.IO) { workspaceStore.writeFile(assignment.id, target, broken) }
            val files = withContext(Dispatchers.IO) { workspaceStore.readWorkspaceFiles(assignment.id) }
            val suite = withContext(Dispatchers.Default) { PyEvaluator(files).runTestSuite(assignment.testFile) }
            _uiState.update {
                it.copy(
                    workspaceFiles = files,
                    selectedFileName = target,
                    editorDraft = broken,
                    hasUnsavedChanges = false,
                    currentTestSuite = suite,
                    liveStatusMessage = "Injected '$faultKind' fault — run repair loop to verify autonomous recovery",
                    toastMessage = "Fault injected into $target"
                )
            }
        }
    }

    fun executeConsoleCommand(rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return
        val state = _uiState.value
        val assignment = state.activeAssignment

        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) { workspaceStore.readWorkspaceFiles(assignment.id) }
            val entry = withContext(Dispatchers.Default) {
                when {
                    cmd == "pytest" || cmd.startsWith("pytest ") -> {
                        val tFile = cmd.removePrefix("pytest").trim().ifEmpty { assignment.testFile }
                        val suite = PyEvaluator(files).runTestSuite(tFile)
                        val out = buildString {
                            if (suite.syntaxError != null) appendLine(suite.syntaxError)
                            suite.tests.forEach { t ->
                                appendLine(if (t.passed) "✓ ${t.name} (${t.durationMs}ms, ${t.stepsExecuted} steps)" else "✗ ${t.name}: ${t.errorMessage}")
                            }
                            if (suite.stdout.isNotBlank()) appendLine("--- stdout ---\n${suite.stdout.trimEnd()}")
                            appendLine("${suite.passedCount}/${suite.totalCount} passed")
                        }
                        ConsoleEntry(System.currentTimeMillis(), cmd, out, suite.syntaxError ?: "", suite.allPassed, suite.totalDurationMs)
                    }
                    cmd.startsWith("python ") -> {
                        val file = cmd.removePrefix("python ").trim()
                        val src = files[file]
                        if (src == null) {
                            ConsoleEntry(System.currentTimeMillis(), cmd, "", "FileNotFoundError: '$file' not in workspace", false, 1)
                        } else {
                            val res = PyEvaluator(files).executeSource(src, file)
                            val out = listOfNotNull(res.stdout.takeIf { it.isNotBlank() }, res.lastExprValue?.let { "=> $it" }).joinToString("\n")
                            ConsoleEntry(System.currentTimeMillis(), cmd, out.ifBlank { "(no output)" }, res.stderr, res.success, res.durationMs)
                        }
                    }
                    cmd == "ast-inspect" -> {
                        val u = analyzer.analyze(files)
                        val out = buildString {
                            appendLine("Files: ${u.files.joinToString()}")
                            u.functions.forEach { fn ->
                                appendLine("  ${fn.fileName}:${fn.line} def ${fn.name}(${fn.params.joinToString()}) -> calls ${fn.calls}")
                            }
                        }
                        ConsoleEntry(System.currentTimeMillis(), cmd, out, "", true, 2)
                    }
                    else -> {
                        val modName = assignment.targetFile.removeSuffix(".py")
                        val script = if (cmd.startsWith("import ") || cmd.startsWith("open(") || cmd.startsWith("eval(") || cmd.startsWith("while ")) {
                            cmd
                        } else {
                            "from $modName import *\n$cmd"
                        }
                        val res = PyEvaluator(files).executeSource(script, "<console>")
                        val out = listOfNotNull(
                            res.stdout.trimEnd().takeIf { it.isNotBlank() },
                            res.lastExprValue?.let { "=> $it" }
                        ).joinToString("\n")
                        ConsoleEntry(System.currentTimeMillis(), cmd, out, res.stderr, res.success, res.durationMs)
                    }
                }
            }
            _uiState.update { it.copy(consoleEntries = listOf(entry) + it.consoleEntries) }
        }
    }

    fun createCustomAssignment(
        title: String,
        targetFileName: String,
        targetCode: String,
        testFileName: String,
        testCode: String
    ) {
        viewModelScope.launch {
            val spec = withContext(Dispatchers.IO) {
                workspaceStore.createCustomAssignment(
                    title = title.ifBlank { targetFileName },
                    targetFileName = targetFileName.ifBlank { "custom_task.py" },
                    targetCode = targetCode,
                    testFileName = testFileName.ifBlank { "test_custom_task.py" },
                    testCode = testCode,
                    description = "Custom executable coding assignment"
                )
            }
            _uiState.update { it.copy(showNewAssignmentDialog = false, toastMessage = "Created workspace ${spec.title}") }
            selectAssignment(spec.id)
        }
    }

    fun deleteLearnedSolution(id: Long) {
        viewModelScope.launch {
            repository.deleteSolution(id)
            _uiState.update { it.copy(toastMessage = "Removed learned rule") }
        }
    }

    fun clearLearnedMemory() {
        viewModelScope.launch {
            repository.clearAllSolutions()
            _uiState.update { it.copy(toastMessage = "Cleared learned solutions & failed approaches") }
        }
    }

    fun clearConsole() {
        _uiState.update { it.copy(consoleEntries = emptyList()) }
    }
}
