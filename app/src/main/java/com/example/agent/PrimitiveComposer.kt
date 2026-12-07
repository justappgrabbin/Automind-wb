package com.example.agent

import com.example.data.LearnedSolutionEntity
import com.example.runtime.PyEvaluator
import com.example.runtime.TestSuiteResult

enum class PyType { STR, LIST_STR, INT, DICT }

data class ExecutablePrimitive(
    val id: String,
    val inputType: PyType,
    val outputType: PyType,
    val requiredImport: String? = null,
    val emitExpr: (String) -> String
)

data class SynthesizedFunctionResult(
    val patchedSource: String,
    val pipelineIds: List<String>,
    val generatedExpr: String,
    val requiredImport: String?,
    val operationsEvaluated: Int,
    val fromSelfExtendedCapability: Boolean,
    val reusedRuleId: Long? = null
)

/**
 * Level 4 (Composition) & Level 5 (Self-Extension) engine.
 * Searches typed chains of verified atomic primitives (plus previously self-extended composite capabilities)
 * to synthesize brand-new working Python functions directly from test behavior, with zero LLM calls.
 */
class PrimitiveComposer {
    private val atomicPrimitives: List<ExecutablePrimitive> = listOf(
        ExecutablePrimitive("LOWERCASE", PyType.STR, PyType.STR) { "$it.lower()" },
        ExecutablePrimitive("STRIP", PyType.STR, PyType.STR) { "$it.strip()" },
        ExecutablePrimitive("SPLIT_WS", PyType.STR, PyType.LIST_STR) { "$it.split()" },
        ExecutablePrimitive("EXTRACT_WORDS", PyType.STR, PyType.LIST_STR, "import re") {
            """re.findall(r"[a-zA-Z0-9']+", $it)"""
        },
        ExecutablePrimitive("UNIQUE", PyType.LIST_STR, PyType.LIST_STR) { "list(set($it))" },
        ExecutablePrimitive("SORT_ASC", PyType.LIST_STR, PyType.LIST_STR) { "sorted($it)" },
        ExecutablePrimitive("SORT_DESC", PyType.LIST_STR, PyType.LIST_STR) { "sorted($it, reverse=True)" },
        ExecutablePrimitive("COUNT", PyType.LIST_STR, PyType.INT) { "len($it)" },
        ExecutablePrimitive("JOIN_SPACE", PyType.LIST_STR, PyType.STR) { """" ".join($it)""" }
    )

    fun synthesizeFunction(
        workspaceFiles: Map<String, String>,
        targetFile: String,
        testFile: String,
        fnName: String,
        expectedOutputSample: String?,
        baselineSuite: TestSuiteResult,
        learnedCapabilities: List<LearnedSolutionEntity>
    ): SynthesizedFunctionResult? {
        val original = workspaceFiles[targetFile] ?: return null
        val fnHeaderRegex = Regex("""^([ \t]*)def\s+$fnName\s*\(\s*([a-zA-Z_][a-zA-Z0-9_]*)\s*\)\s*:""", RegexOption.MULTILINE)
        val headerMatch = fnHeaderRegex.find(original) ?: return null
        val indent = headerMatch.groupValues[1]
        val paramName = headerMatch.groupValues[2]

        val targetType = inferOutputType(expectedOutputSample)
        var ops = 0

        // 1. First try previously Self-Extended L5 composite capabilities from Room!
        val l5Caps = learnedCapabilities.filter { it.learningLevel >= 5 && !it.primitivePipeline.isNullOrBlank() }
        for (cap in l5Caps) {
            val ids = cap.primitivePipeline!!.split(">").filter { it.isNotBlank() }
            val chain = ids.mapNotNull { id -> atomicPrimitives.firstOrNull { it.id == id } }
            if (chain.isEmpty()) continue
            val (expr, reqImport) = buildChainExpression(paramName, chain)
            val candidate = replaceFunctionBody(original, fnName, indent, "return $expr", reqImport)
            ops++
            val res = evaluate(workspaceFiles, targetFile, candidate, testFile)
            if (res.syntaxError == null && res.passedCount > baselineSuite.passedCount) {
                return SynthesizedFunctionResult(
                    patchedSource = candidate,
                    pipelineIds = ids,
                    generatedExpr = expr,
                    requiredImport = reqImport,
                    operationsEvaluated = ops,
                    fromSelfExtendedCapability = true,
                    reusedRuleId = cap.id
                )
            }
        }

        // 2. Type-guided BFS over atomic primitive compositions (depth 1..4)
        data class Node(val chain: List<ExecutablePrimitive>, val currentType: PyType)
        val queue = ArrayDeque<Node>()
        atomicPrimitives.filter { it.inputType == PyType.STR }.forEach { p ->
            queue.addLast(Node(listOf(p), p.outputType))
        }

        var bestResult: SynthesizedFunctionResult? = null
        var bestPassed = baselineSuite.passedCount
        val fnTestPrefix = fnName.lowercase()

        while (queue.isNotEmpty() && ops < 160) {
            val node = queue.removeFirst()
            if (targetType == null || node.currentType == targetType) {
                val (expr, reqImport) = buildChainExpression(paramName, node.chain)
                val candidate = replaceFunctionBody(original, fnName, indent, "return $expr", reqImport)
                ops++
                val res = evaluate(workspaceFiles, targetFile, candidate, testFile)
                if (res.syntaxError == null && res.passedCount > bestPassed) {
                    bestPassed = res.passedCount
                    bestResult = SynthesizedFunctionResult(
                        patchedSource = candidate,
                        pipelineIds = node.chain.map { it.id },
                        generatedExpr = expr,
                        requiredImport = reqImport,
                        operationsEvaluated = ops,
                        fromSelfExtendedCapability = false
                    )
                    val allFnTestsPass = res.tests
                        .filter { it.name.lowercase().contains(fnTestPrefix) }
                        .let { matching -> matching.isNotEmpty() && matching.all { it.passed } }
                    if (res.allPassed || allFnTestsPass) return bestResult
                }
            }

            if (node.chain.size < 4) {
                val lastId = node.chain.last().id
                for (next in atomicPrimitives) {
                    if (next.inputType != node.currentType) continue
                    // Prune redundant or conflicting primitive combinations
                    if (next.id == lastId || node.chain.any { it.id == next.id }) continue
                    if (next.id == "JOIN_SPACE" && targetType != PyType.STR) continue
                    if (next.id == "STRIP" && node.chain.any { it.id == "LOWERCASE" }) continue
                    if (lastId == "STRIP" && (next.id == "SPLIT_WS" || next.id == "EXTRACT_WORDS")) continue
                    if (next.id == "SORT_DESC" && node.chain.any { it.id == "SORT_ASC" }) continue
                    if (next.id == "SORT_ASC" && node.chain.any { it.id == "SORT_DESC" }) continue
                    queue.addLast(Node(node.chain + next, next.outputType))
                }
            }
        }

        return bestResult
    }

    private fun inferOutputType(sample: String?): PyType? {
        val s = sample?.trim() ?: return null
        return when {
            s.startsWith("[") -> PyType.LIST_STR
            s.startsWith("{") -> PyType.DICT
            s.startsWith("\"") || s.startsWith("'") -> PyType.STR
            s.toLongOrNull() != null -> PyType.INT
            else -> null
        }
    }

    private fun buildChainExpression(paramName: String, chain: List<ExecutablePrimitive>): Pair<String, String?> {
        var expr = paramName
        var reqImport: String? = null
        for (p in chain) {
            expr = p.emitExpr(expr)
            if (p.requiredImport != null) reqImport = p.requiredImport
        }
        return expr to reqImport
    }

    private fun replaceFunctionBody(
        source: String,
        fnName: String,
        indent: String,
        newBodyLine: String,
        requiredImport: String?
    ): String {
        val lines = source.lines().toMutableList()
        val start = lines.indexOfFirst { Regex("""^\s*def\s+$fnName\s*\(""").containsMatchIn(it) }
        if (start < 0) return source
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
        val bodyIndent = "$indent    "
        val updatedLines = buildList {
            addAll(lines.subList(0, start + 1))
            add("$bodyIndent$newBodyLine")
            if (end + 1 < lines.size) {
                add("")
                addAll(lines.subList(end + 1, lines.size))
            }
        }
        var out = updatedLines.joinToString("\n")
        if (!requiredImport.isNullOrBlank() && !out.contains(requiredImport)) {
            out = "$requiredImport\n\n$out"
        }
        return out
    }

    private fun evaluate(
        workspaceFiles: Map<String, String>,
        targetFile: String,
        candidate: String,
        testFile: String
    ): TestSuiteResult {
        val modified = workspaceFiles.toMutableMap()
        modified[targetFile] = candidate
        return PyEvaluator(modified).runTestSuite(testFile)
    }
}
