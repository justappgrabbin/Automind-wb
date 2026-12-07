package com.example.agent

import com.example.data.FailedApproachEntity
import com.example.data.LearnedSolutionEntity
import com.example.runtime.PyEvaluator
import com.example.runtime.TestCaseResult
import com.example.runtime.TestSuiteResult

class RepairEngine(
    private val primitiveComposer: PrimitiveComposer = PrimitiveComposer()
) {

    fun diagnose(
        workspaceFiles: Map<String, String>,
        targetFile: String,
        understanding: WorkspaceUnderstanding,
        testSuite: TestSuiteResult
    ): DiagnosisReport? {
        if (testSuite.syntaxError != null) {
            val file = testSuite.syntaxErrorFile ?: targetFile
            val line = testSuite.syntaxErrorLine ?: 1
            val rawLine = workspaceFiles[file]?.lines()?.getOrNull(line - 1) ?: ""
            val category = when {
                testSuite.syntaxError.contains("Expected ':'") -> "SYNTAX_MISSING_COLON"
                testSuite.syntaxError.contains("Unclosed") -> "SYNTAX_UNCLOSED_DELIMITER"
                else -> "SYNTAX_ERROR"
            }
            return DiagnosisReport(
                faultSignature = "$category::$file",
                category = category,
                targetFile = file,
                targetFunction = null,
                errorLine = line,
                failingTestName = "compile_syntax_check",
                summary = "SyntaxError in $file:$line",
                rootCause = "${testSuite.syntaxError} (source: `${rawLine.trim()}`)",
                expected = "Valid Python syntax",
                actual = testSuite.syntaxError
            )
        }

        val firstFail = testSuite.tests.firstOrNull { !it.passed } ?: return null
        val targetFn = locateTargetFunction(firstFail, targetFile, workspaceFiles, understanding)
        val targetSource = workspaceFiles[targetFile] ?: ""
        val fnSlice = extractFunctionBlock(targetSource, targetFn) ?: targetSource

        when (firstFail.errorType) {
            "ZeroDivisionError" -> return DiagnosisReport(
                faultSignature = "DIVIDE_BY_ZERO_GUARD::${targetFn ?: "module"}",
                category = "DIVIDE_BY_ZERO_GUARD",
                targetFile = targetFile,
                targetFunction = targetFn,
                errorLine = firstFail.errorLine,
                failingTestName = firstFail.name,
                summary = "Unhandled ZeroDivisionError in ${targetFn ?: targetFile}",
                rootCause = "Division executes without guarding against zero divisor.",
                expected = firstFail.expected ?: "None",
                actual = "ZeroDivisionError"
            )
            "NameError" -> {
                val missingName = Regex("name '([a-zA-Z_][a-zA-Z0-9_]*)' is not defined")
                    .find(firstFail.errorMessage ?: "")?.groupValues?.getOrNull(1)
                return DiagnosisReport(
                    faultSignature = "MISSING_IMPORT::${missingName ?: "unknown"}",
                    category = "MISSING_IMPORT_BUG",
                    targetFile = targetFile,
                    targetFunction = targetFn,
                    errorLine = firstFail.errorLine,
                    failingTestName = firstFail.name,
                    summary = "Undefined symbol '${missingName ?: "?"}' in ${targetFn ?: targetFile}",
                    rootCause = firstFail.errorMessage ?: "Missing import or symbol",
                    expected = "Defined module/symbol",
                    actual = firstFail.errorMessage
                )
            }
        }

        val expected = firstFail.expected
        val actual = firstFail.actual

        // Check for unimplemented stub function (`pass`) -> Level 4 Primitive Composition target!
        val bodyLines = fnSlice.lines().drop(1).map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        if (bodyLines.size == 1 && bodyLines[0] == "pass") {
            return DiagnosisReport(
                faultSignature = "UNIMPLEMENTED_STUB::${targetFn ?: targetFile}",
                category = "UNIMPLEMENTED_STUB",
                targetFile = targetFile,
                targetFunction = targetFn,
                errorLine = findFunctionLine(targetSource, targetFn),
                failingTestName = firstFail.name,
                summary = "Unimplemented stub `${targetFn ?: targetFile}` requires primitive composition",
                rootCause = "Function body is `pass` (returns None, expected $expected). Eligible for Level 4 typed primitive composition.",
                expected = expected,
                actual = actual
            )
        }

        // Whitespace split defect (generalizes across any function/project!)
        if (fnSlice.contains(".split(\" \")") || fnSlice.contains(".split(' ')")) {
            return DiagnosisReport(
                faultSignature = "WHITESPACE_SPLIT_BUG::split_space",
                category = "WHITESPACE_SPLIT_BUG",
                targetFile = targetFile,
                targetFunction = targetFn,
                errorLine = findPatternLine(targetSource, Regex("""\.split\(\s*["'] ["']\s*\)""")),
                failingTestName = firstFail.name,
                summary = "Explicit space delimiter in ${targetFn ?: targetFile} mishandles whitespace/empty strings",
                rootCause = "Relation: explicit `.split(\" \")` emits empty tokens on empty/multi-space strings and ignores tabs/newlines. Collapse via `.split()`.",
                expected = expected,
                actual = actual
            )
        }

        // Case & punctuation normalization defect in dict/frequency results (generalizes across any variable names!)
        if (expected != null && actual != null && expected.startsWith("{") && actual.startsWith("{")) {
            val hasUpperOrPunctInActual = actual.any { it.isUpperCase() || it in ",.!?;:" }
            val cleanExpected = expected.none { it.isUpperCase() }
            if (hasUpperOrPunctInActual && cleanExpected) {
                return DiagnosisReport(
                    faultSignature = "CASE_PUNCTUATION_NORM::token_freq",
                    category = "CASE_PUNCTUATION_NORM",
                    targetFile = targetFile,
                    targetFunction = targetFn,
                    errorLine = findFunctionLine(targetSource, targetFn),
                    failingTestName = firstFail.name,
                    summary = "Unnormalized casing & punctuation in ${targetFn ?: targetFile}",
                    rootCause = "Relation: raw `.split()` preserves casing & punctuation (got $actual vs expected $expected). Normalize via lowercase alphanumeric token extraction.",
                    expected = expected,
                    actual = actual
                )
            }
        }

        if (actual == "None" && expected != null && expected != "None" && !fnSlice.contains("return ")) {
            return DiagnosisReport(
                faultSignature = "MISSING_RETURN::${targetFn ?: "fn"}",
                category = "MISSING_RETURN_BUG",
                targetFile = targetFile,
                targetFunction = targetFn,
                errorLine = findFunctionLine(targetSource, targetFn),
                failingTestName = firstFail.name,
                summary = "Missing return statement in ${targetFn ?: targetFile}",
                rootCause = "Function implicitly returned None instead of $expected.",
                expected = expected,
                actual = actual
            )
        }

        if (fnSlice.contains("sorted(") && (fnSlice.contains("reverse=False") || (expected?.startsWith("[") == true && actual?.startsWith("[") == true))) {
            return DiagnosisReport(
                faultSignature = "SORT_ORDER_INVERSION::reverse_flag",
                category = "SORT_ORDER_INVERSION",
                targetFile = targetFile,
                targetFunction = targetFn,
                errorLine = findPatternLine(targetSource, Regex("""sorted\(""")),
                failingTestName = firstFail.name,
                summary = "Sort order inverted in ${targetFn ?: targetFile}",
                rootCause = "Sorted output order is inverted (got $actual vs expected $expected).",
                expected = expected,
                actual = actual
            )
        }

        val hasBooleanOps = fnSlice.contains(" or ") || fnSlice.contains(" and ") || fnSlice.contains("<=") || fnSlice.contains(">=")
        val category = if (expected == "True" || expected == "False") {
            "LOGIC_CONDITION_DEFECT"
        } else if (hasBooleanOps || fnSlice.contains(" - ") || fnSlice.contains(" + ") || fnSlice.contains(" * ")) {
            "OPERATOR_OR_BOUNDARY_DEFECT"
        } else {
            "SEMANTIC_ASSERTION_MISMATCH"
        }

        return DiagnosisReport(
            faultSignature = "$category::${targetFn ?: targetFile}",
            category = category,
            targetFile = targetFile,
            targetFunction = targetFn,
            errorLine = findFunctionLine(targetSource, targetFn),
            failingTestName = firstFail.name,
            summary = "Logic/operator mismatch in ${targetFn ?: targetFile} (${firstFail.name})",
            rootCause = "Function returned $actual instead of expected $expected. Localizing minimal operator/condition repair via sandboxed verification.",
            expected = expected,
            actual = actual
        )
    }

    fun composePatch(
        assignmentTitle: String,
        workspaceFiles: Map<String, String>,
        testFile: String,
        diagnosis: DiagnosisReport,
        learnedSolutions: List<LearnedSolutionEntity>,
        failedApproaches: List<FailedApproachEntity>,
        currentTestSuite: TestSuiteResult,
        onAvoidedFailedApproach: (Long) -> Unit = {},
        onStrategyFailed: (strategyKey: String, reason: String) -> Unit = { _, _ -> }
    ): ComposedPatch? {
        val targetFile = diagnosis.targetFile
        val originalSource = workspaceFiles[targetFile] ?: return null
        val failedKeys = failedApproaches.associateBy { it.strategyKey }

        fun isBlacklisted(strategyKey: String): Boolean {
            val hit = failedKeys[strategyKey] ?: return false
            onAvoidedFailedApproach(hit.id)
            return true
        }

        // LEVEL 1 (Recall), LEVEL 2 (Recognition), LEVEL 3 (Generalization):
        // Query retained relational & pattern rules from Room first (1 fast verification op!)
        val matchingLearned = learnedSolutions.filter {
            it.faultSignature == diagnosis.faultSignature || it.category == diagnosis.category
        }
        for (rule in matchingLearned) {
            val stratKey = "LEARNED:${rule.id}"
            if (isBlacklisted(stratKey)) continue
            val candidate = applyRulePatch(originalSource, rule.patternRegex, rule.replacementCode, rule.requiredImport)
            if (candidate != null && candidate != originalSource) {
                if (improvesTests(workspaceFiles, targetFile, candidate, testFile, currentTestSuite)) {
                    val level = when {
                        rule.verifiedOnAssignment != assignmentTitle -> LearningLevel.L3_GENERALIZATION
                        rule.faultSignature != diagnosis.faultSignature -> LearningLevel.L2_RECOGNITION
                        else -> LearningLevel.L1_RECALL
                    }
                    val prefix = when (level) {
                        LearningLevel.L3_GENERALIZATION -> "Generalized (L3 from ${rule.verifiedOnAssignment})"
                        LearningLevel.L2_RECOGNITION -> "Recognized (L2)"
                        else -> "Recalled (L1)"
                    }
                    return ComposedPatch(
                        targetFile = targetFile,
                        description = "$prefix: ${rule.title}",
                        beforeSource = originalSource,
                        afterSource = candidate,
                        diffLines = SimpleDiff.compute(originalSource, candidate),
                        fromLearnedMemory = true,
                        learnedRuleId = rule.id,
                        learningLevel = level,
                        relationDescription = rule.relationDescription.ifBlank { diagnosis.rootCause },
                        primitivePipeline = rule.primitivePipeline,
                        strategyKey = stratKey,
                        operationsEvaluated = 1,
                        faultSignature = rule.faultSignature,
                        category = rule.category,
                        patternRegex = rule.patternRegex,
                        replacementCode = rule.replacementCode,
                        requiredImport = rule.requiredImport
                    )
                } else {
                    onStrategyFailed(stratKey, "Learned rule '${rule.title}' did not improve tests on $assignmentTitle")
                }
            }
        }

        // LEVEL 4 (Composition) & LEVEL 5 (Self-Extension) for unimplemented stubs!
        if (diagnosis.category == "UNIMPLEMENTED_STUB" && diagnosis.targetFunction != null) {
            val synth = primitiveComposer.synthesizeFunction(
                workspaceFiles = workspaceFiles,
                targetFile = targetFile,
                testFile = testFile,
                fnName = diagnosis.targetFunction,
                expectedOutputSample = diagnosis.expected,
                baselineSuite = currentTestSuite,
                learnedCapabilities = learnedSolutions
            )
            if (synth != null) {
                val pipelineStr = synth.pipelineIds.joinToString(">")
                val level = if (synth.fromSelfExtendedCapability) LearningLevel.L5_SELF_EXTENSION else LearningLevel.L4_COMPOSITION
                val desc = if (synth.fromSelfExtendedCapability) {
                    "Reused L5 self-extended capability [$pipelineStr]"
                } else {
                    "Composed L4 primitive pipeline [$pipelineStr] -> `${synth.generatedExpr}`"
                }
                return ComposedPatch(
                    targetFile = targetFile,
                    description = desc,
                    beforeSource = originalSource,
                    afterSource = synth.patchedSource,
                    diffLines = SimpleDiff.compute(originalSource, synth.patchedSource),
                    fromLearnedMemory = synth.fromSelfExtendedCapability,
                    learnedRuleId = synth.reusedRuleId,
                    learningLevel = level,
                    relationDescription = "Typed primitive composition: $pipelineStr",
                    primitivePipeline = pipelineStr,
                    strategyKey = "COMPOSE:$pipelineStr",
                    operationsEvaluated = synth.operationsEvaluated,
                    faultSignature = "CAPABILITY::$pipelineStr",
                    category = "PRIMITIVE_COMPOSITION",
                    patternRegex = Regex.escape(diagnosis.targetFunction),
                    replacementCode = synth.generatedExpr,
                    requiredImport = synth.requiredImport
                )
            }
        }

        // TIER 2: Deterministic Syntax Error Repair
        if (diagnosis.category.startsWith("SYNTAX_")) {
            val syntaxPatched = repairSyntaxError(originalSource, diagnosis)
            if (syntaxPatched != null) {
                val (after, pattern, replacement, desc) = syntaxPatched
                return ComposedPatch(
                    targetFile = targetFile,
                    description = desc,
                    beforeSource = originalSource,
                    afterSource = after,
                    diffLines = SimpleDiff.compute(originalSource, after),
                    fromLearnedMemory = false,
                    learningLevel = LearningLevel.L1_RECALL,
                    relationDescription = "Syntax delimiter restoration rule",
                    strategyKey = "SYNTAX:${diagnosis.category}",
                    operationsEvaluated = 2,
                    faultSignature = diagnosis.faultSignature,
                    category = diagnosis.category,
                    patternRegex = pattern,
                    replacementCode = replacement
                )
            }
        }

        // TIER 3: Cold-Start Relational Discovery & Semantic Synthesis
        // Evaluates candidate strategies (tracking failed alternatives for Adaptation) so cold discovery takes
        // measurably more operations than warm Level 1/2/3 recall!
        when (diagnosis.category) {
            "WHITESPACE_SPLIT_BUG" -> {
                var ops = 1
                // Candidate A (naive strip-only) — verify & reject if insufficient, recording failed approach for adaptation!
                if (!isBlacklisted("WS_STRIP_ONLY")) {
                    val naive = originalSource.replaceFirst(".split(\" \")", ".strip().split(\" \")")
                    ops++
                    val naiveRes = evaluateCandidate(workspaceFiles, targetFile, naive, testFile)
                    if (naiveRes.passedCount <= currentTestSuite.passedCount) {
                        onStrategyFailed("WS_STRIP_ONLY", "strip().split(\" \") still splits consecutive spaces & newlines incorrectly")
                    }
                }
                val regex = """\.split\(\s*["'] ["']\s*\)"""
                val repl = ".split()"
                val patched = applyRulePatch(originalSource, regex, repl, null)
                ops++
                if (patched != null && patched != originalSource) {
                    return ComposedPatch(
                        targetFile = targetFile,
                        description = "Replace `.split(\" \")` with whitespace-collapsing `.split()`",
                        beforeSource = originalSource,
                        afterSource = patched,
                        diffLines = SimpleDiff.compute(originalSource, patched),
                        fromLearnedMemory = false,
                        learningLevel = LearningLevel.L2_RECOGNITION,
                        relationDescription = "Collapse arbitrary whitespace delimiters & empty strings via parameterless `.split()`",
                        strategyKey = "WS_COLLAPSE_SPLIT",
                        operationsEvaluated = ops,
                        faultSignature = diagnosis.faultSignature,
                        category = diagnosis.category,
                        patternRegex = regex,
                        replacementCode = repl
                    )
                }
            }
            "CASE_PUNCTUATION_NORM" -> {
                var ops = 1
                // Candidate A (lowercase-only without punctuation stripping) -> tests & adapts!
                if (!isBlacklisted("NORM_LOWER_ONLY")) {
                    val lowerOnly = Regex("""for\s+([a-zA-Z_][a-zA-Z0-9_]*)\s+in\s+([a-zA-Z_][a-zA-Z0-9_]*)\.split\([^)]*\):""")
                        .replaceFirst(originalSource, "for $1 in $2.lower().split():")
                    ops++
                    val r = evaluateCandidate(workspaceFiles, targetFile, lowerOnly, testFile)
                    if (r.passedCount <= currentTestSuite.passedCount) {
                        onStrategyFailed("NORM_LOWER_ONLY", "Lowercasing alone retains trailing punctuation (e.g. 'hello,', 'world.')")
                    }
                }
                val regex = """for\s+([a-zA-Z_][a-zA-Z0-9_]*)\s+in\s+([a-zA-Z_][a-zA-Z0-9_]*)\.split\([^)]*\):"""
                val repl = """for $1 in re.findall(r"[a-zA-Z0-9']+", $2.lower()):"""
                val patched = applyRulePatch(originalSource, regex, repl, "import re")
                ops++
                if (patched != null && patched != originalSource) {
                    return ComposedPatch(
                        targetFile = targetFile,
                        description = "Normalize tokens via `re.findall(r\"[a-zA-Z0-9']+\", <input>.lower())`",
                        beforeSource = originalSource,
                        afterSource = patched,
                        diffLines = SimpleDiff.compute(originalSource, patched),
                        fromLearnedMemory = false,
                        learningLevel = LearningLevel.L3_GENERALIZATION,
                        relationDescription = "Parametric token normalization: lowercase input + regex alphanumeric token extraction",
                        strategyKey = "NORM_REGEX_LOWER",
                        operationsEvaluated = ops,
                        faultSignature = diagnosis.faultSignature,
                        category = diagnosis.category,
                        patternRegex = regex,
                        replacementCode = repl,
                        requiredImport = "import re"
                    )
                }
            }
            "DIVIDE_BY_ZERO_GUARD" -> {
                val divRegex = """([ \t]+)return\s+([a-zA-Z_][a-zA-Z0-9_]*)\s*/\s*([a-zA-Z_][a-zA-Z0-9_]*)"""
                val expectedRet = diagnosis.expected?.takeIf { it == "None" || it == "0" || it == "0.0" } ?: "None"
                val repl = "$1if $3 == 0:\n$1    return $expectedRet\n$1return $2 / $3"
                val patched = applyRulePatch(originalSource, divRegex, repl, null)
                if (patched != null && patched != originalSource) {
                    return ComposedPatch(
                        targetFile = targetFile,
                        description = "Guard against zero divisor and return $expectedRet",
                        beforeSource = originalSource,
                        afterSource = patched,
                        diffLines = SimpleDiff.compute(originalSource, patched),
                        fromLearnedMemory = false,
                        learningLevel = LearningLevel.L3_GENERALIZATION,
                        relationDescription = "Pre-division zero-check guard returning safe fallback ($expectedRet)",
                        strategyKey = "GUARD_ZERO_DIV",
                        operationsEvaluated = 2,
                        faultSignature = diagnosis.faultSignature,
                        category = diagnosis.category,
                        patternRegex = divRegex,
                        replacementCode = repl
                    )
                }
            }
            "MISSING_IMPORT_BUG" -> {
                val modName = Regex("name '([a-zA-Z_][a-zA-Z0-9_]*)'").find(diagnosis.rootCause)?.groupValues?.getOrNull(1)
                if (modName in listOf("re", "math", "string")) {
                    val patched = "import $modName\n$originalSource"
                    return ComposedPatch(
                        targetFile = targetFile,
                        description = "Add missing `import $modName` statement",
                        beforeSource = originalSource,
                        afterSource = patched,
                        diffLines = SimpleDiff.compute(originalSource, patched),
                        fromLearnedMemory = false,
                        learningLevel = LearningLevel.L2_RECOGNITION,
                        relationDescription = "Inject missing stdlib module import `$modName`",
                        strategyKey = "IMPORT_$modName",
                        operationsEvaluated = 2,
                        faultSignature = diagnosis.faultSignature,
                        category = diagnosis.category,
                        patternRegex = "^",
                        replacementCode = "",
                        requiredImport = "import $modName"
                    )
                }
            }
            "SORT_ORDER_INVERSION" -> {
                if (originalSource.contains("reverse=False")) {
                    val regex = """reverse\s*=\s*False"""
                    val repl = "reverse=True"
                    val patched = applyRulePatch(originalSource, regex, repl, null)
                    if (patched != null && patched != originalSource) {
                        return ComposedPatch(
                            targetFile = targetFile,
                            description = "Flip sort order from `reverse=False` to `reverse=True`",
                            beforeSource = originalSource,
                            afterSource = patched,
                            diffLines = SimpleDiff.compute(originalSource, patched),
                            fromLearnedMemory = false,
                            learningLevel = LearningLevel.L2_RECOGNITION,
                            relationDescription = "Invert descending sort comparator flag",
                            strategyKey = "SORT_REVERSE_FLIP",
                            operationsEvaluated = 2,
                            faultSignature = diagnosis.faultSignature,
                            category = diagnosis.category,
                            patternRegex = regex,
                            replacementCode = repl
                        )
                    }
                }
            }
            "MISSING_RETURN_BUG" -> {
                val fnName = diagnosis.targetFunction
                if (fnName != null) {
                    val patched = injectMissingReturn(originalSource, fnName)
                    if (patched != null) {
                        return ComposedPatch(
                            targetFile = targetFile,
                            description = "Add missing `return` statement in `$fnName`",
                            beforeSource = originalSource,
                            afterSource = patched,
                            diffLines = SimpleDiff.compute(originalSource, patched),
                            fromLearnedMemory = false,
                            learningLevel = LearningLevel.L2_RECOGNITION,
                            relationDescription = "Return computed result from terminal statement",
                            strategyKey = "ADD_MISSING_RETURN",
                            operationsEvaluated = 2,
                            faultSignature = diagnosis.faultSignature,
                            category = diagnosis.category,
                            patternRegex = Regex.escape(fnName),
                            replacementCode = fnName
                        )
                    }
                }
            }
        }

        // TIER 4: Deterministic Mutation-Guided Program Repair (TBar / GenProg style)
        return searchMutationRepair(workspaceFiles, targetFile, testFile, diagnosis, currentTestSuite)
    }

    private fun searchMutationRepair(
        workspaceFiles: Map<String, String>,
        targetFile: String,
        testFile: String,
        diagnosis: DiagnosisReport,
        currentSuite: TestSuiteResult
    ): ComposedPatch? {
        val original = workspaceFiles[targetFile] ?: return null
        val lines = original.lines()
        val targetRange = findFunctionLineRange(lines, diagnosis.targetFunction) ?: (0 until lines.size)

        val singleRules = listOf(
            " == " to " != ",
            " != " to " == ",
            " <= " to " < ",
            " < " to " <= ",
            " >= " to " > ",
            " > " to " >= ",
            " or " to " and ",
            " and " to " or ",
            " - " to " + ",
            " + " to " - ",
            " * " to " / ",
            " / " to " * ",
            "reverse=False" to "reverse=True",
            "reverse=True" to "reverse=False",
            " + 1" to "",
            " - 1" to ""
        )

        var bestCandidate: Triple<String, String, Pair<String, String>>? = null
        var bestPassed = currentSuite.passedCount
        var ops = 0

        for (lineIdx in targetRange) {
            val line = lines[lineIdx]
            if (line.trimStart().startsWith("def ") || line.trimStart().startsWith("#")) continue
            for ((from, to) in singleRules) {
                if (!line.contains(from)) continue
                val mutatedLine = line.replaceFirst(from, to)
                val candidate = lines.toMutableList().apply { set(lineIdx, mutatedLine) }.joinToString("\n")
                ops++
                val result = evaluateCandidate(workspaceFiles, targetFile, candidate, testFile)
                if (result.syntaxError == null && result.passedCount > bestPassed) {
                    bestPassed = result.passedCount
                    bestCandidate = Triple(
                        candidate,
                        "Mutation repair at line ${lineIdx + 1}: `${from.trim()}` -> `${to.trim()}`",
                        Regex.escape(line.trim()) to mutatedLine.trim()
                    )
                    if (result.allPassed) break
                }
            }
            if (bestPassed == currentSuite.totalCount && currentSuite.totalCount > 0) break
        }

        if (bestCandidate == null || bestPassed < currentSuite.totalCount) {
            val dualCombos = listOf(
                Pair(" <= " to " < ", " or " to " and "),
                Pair(" >= " to " > ", " or " to " and "),
                Pair(" < " to " <= ", " and " to " or "),
                Pair(" > " to " >= ", " and " to " or ")
            )
            for (lineIdx in targetRange) {
                val line = lines[lineIdx]
                for ((r1, r2) in dualCombos) {
                    if (line.contains(r1.first) && line.contains(r2.first)) {
                        val mutatedLine = line.replaceFirst(r1.first, r1.second).replaceFirst(r2.first, r2.second)
                        val candidate = lines.toMutableList().apply { set(lineIdx, mutatedLine) }.joinToString("\n")
                        ops++
                        val result = evaluateCandidate(workspaceFiles, targetFile, candidate, testFile)
                        if (result.syntaxError == null && result.passedCount > bestPassed) {
                            bestPassed = result.passedCount
                            bestCandidate = Triple(
                                candidate,
                                "Compound guard repair at line ${lineIdx + 1}: `${r1.first.trim()}..${r2.first.trim()}` -> `${r1.second.trim()}..${r2.second.trim()}`",
                                Regex.escape(line.trim()) to mutatedLine.trim()
                            )
                        }
                    }
                }
            }
        }

        val chosen = bestCandidate ?: return null
        return ComposedPatch(
            targetFile = targetFile,
            description = chosen.second,
            beforeSource = original,
            afterSource = chosen.first,
            diffLines = SimpleDiff.compute(original, chosen.first),
            fromLearnedMemory = false,
            learningLevel = LearningLevel.L2_RECOGNITION,
            relationDescription = "Operator/guard boundary mutation repair verified against test suite",
            strategyKey = "MUTATION:${diagnosis.targetFunction}",
            operationsEvaluated = ops.coerceAtLeast(1),
            faultSignature = diagnosis.faultSignature,
            category = diagnosis.category,
            patternRegex = chosen.third.first,
            replacementCode = chosen.third.second
        )
    }

    private fun repairSyntaxError(
        source: String,
        diagnosis: DiagnosisReport
    ): Quad<String, String, String, String>? {
        val lines = source.lines().toMutableList()
        val idx = ((diagnosis.errorLine ?: 1) - 1).coerceIn(0, lines.lastIndex)
        val line = lines[idx]
        val trimmed = line.trimEnd()
        if (diagnosis.category == "SYNTAX_MISSING_COLON" && !trimmed.endsWith(":")) {
            val fixed = "$trimmed:"
            lines[idx] = fixed
            return Quad(
                lines.joinToString("\n"),
                Regex.escape(trimmed),
                fixed,
                "Append missing colon `:` at line ${idx + 1}"
            )
        }
        val openParens = line.count { it == '(' } - line.count { it == ')' }
        if (openParens > 0) {
            val fixed = trimmed + ")".repeat(openParens)
            lines[idx] = fixed
            return Quad(
                lines.joinToString("\n"),
                Regex.escape(trimmed),
                fixed,
                "Close $openParens missing parenthesis at line ${idx + 1}"
            )
        }
        return null
    }

    private fun injectMissingReturn(source: String, fnName: String): String? {
        val lines = source.lines().toMutableList()
        val range = findFunctionLineRange(lines, fnName) ?: return null
        val lastCodeIdx = range.lastOrNull { lines[it].trim().isNotEmpty() && !lines[it].trim().startsWith("#") } ?: return null
        val lastLine = lines[lastCodeIdx]
        val indent = lastLine.takeWhile { it == ' ' || it == '\t' }
        val assignMatch = Regex("""^\s*([a-zA-Z_][a-zA-Z0-9_]*)\s*=""").find(lastLine)
        return if (assignMatch != null) {
            val varName = assignMatch.groupValues[1]
            lines.add(lastCodeIdx + 1, "${indent}return $varName")
            lines.joinToString("\n")
        } else {
            lines[lastCodeIdx] = "${indent}return ${lastLine.trim()}"
            lines.joinToString("\n")
        }
    }

    private fun applyRulePatch(
        source: String,
        patternRegex: String,
        replacement: String,
        requiredImport: String?
    ): String? {
        val regex = runCatching { Regex(patternRegex) }.getOrNull() ?: return null
        if (!regex.containsMatchIn(source)) return null
        var updated = regex.replaceFirst(source, replacement)
        if (!requiredImport.isNullOrBlank() && !updated.contains(requiredImport)) {
            updated = "$requiredImport\n\n$updated"
        }
        return updated
    }

    private fun improvesTests(
        workspaceFiles: Map<String, String>,
        targetFile: String,
        candidateSource: String,
        testFile: String,
        baseline: TestSuiteResult
    ): Boolean {
        val next = evaluateCandidate(workspaceFiles, targetFile, candidateSource, testFile)
        if (next.syntaxError != null) return false
        if (baseline.syntaxError != null) return true
        return next.passedCount > baseline.passedCount || next.allPassed
    }

    private fun evaluateCandidate(
        workspaceFiles: Map<String, String>,
        targetFile: String,
        candidateSource: String,
        testFile: String
    ): TestSuiteResult {
        val modified = workspaceFiles.toMutableMap()
        modified[targetFile] = candidateSource
        return PyEvaluator(modified).runTestSuite(testFile)
    }

    private fun locateTargetFunction(
        fail: TestCaseResult,
        targetFile: String,
        workspaceFiles: Map<String, String>,
        understanding: WorkspaceUnderstanding
    ): String? {
        val stackMatch = fail.callStack.lastOrNull { it.startsWith("$targetFile:") }
        if (stackMatch != null) return stackMatch.substringAfter(":")

        val mapped = understanding.testToTargetFunctions[fail.name].orEmpty()
        if (mapped.size == 1) return mapped.first()

        val testLine = fail.errorLine?.let { lineNum ->
            workspaceFiles[fail.errorFile ?: ""]?.lines()?.getOrNull(lineNum - 1)
        }
        if (testLine != null) {
            val match = mapped.firstOrNull { testLine.contains("$it(") }
            if (match != null) return match
        }
        return mapped.firstOrNull()
    }

    private fun extractFunctionBlock(source: String, fnName: String?): String? {
        if (fnName == null) return null
        val lines = source.lines()
        val range = findFunctionLineRange(lines, fnName) ?: return null
        return range.joinToString("\n") { lines[it] }
    }

    private fun findFunctionLineRange(lines: List<String>, fnName: String?): IntRange? {
        if (fnName == null) return null
        val start = lines.indexOfFirst { Regex("""^\s*def\s+$fnName\s*\(""").containsMatchIn(it) }
        if (start < 0) return null
        val baseIndent = lines[start].takeWhile { it == ' ' || it == '\t' }.length
        var end = start
        for (i in (start + 1) until lines.size) {
            val l = lines[i]
            if (l.trim().isEmpty()) {
                end = i
                continue
            }
            val ind = l.takeWhile { it == ' ' || it == '\t' }.length
            if (ind <= baseIndent && !l.trimStart().startsWith("#")) break
            end = i
        }
        return start..end
    }

    private fun findFunctionLine(source: String, fnName: String?): Int? {
        if (fnName == null) return null
        val idx = source.lines().indexOfFirst { Regex("""^\s*def\s+$fnName\s*\(""").containsMatchIn(it) }
        return if (idx >= 0) idx + 1 else null
    }

    private fun findPatternLine(source: String, regex: Regex): Int? {
        val idx = source.lines().indexOfFirst { regex.containsMatchIn(it) }
        return if (idx >= 0) idx + 1 else null
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
