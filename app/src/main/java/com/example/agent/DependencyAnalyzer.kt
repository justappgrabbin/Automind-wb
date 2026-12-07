package com.example.agent

import com.example.runtime.PyExpr
import com.example.runtime.PyLexer
import com.example.runtime.PyModule
import com.example.runtime.PyParser
import com.example.runtime.PyStmt

class DependencyAnalyzer {
    fun analyze(workspaceFiles: Map<String, String>): WorkspaceUnderstanding {
        val imports = linkedMapOf<String, MutableList<String>>()
        val functions = mutableListOf<FunctionSymbol>()
        val testToTarget = linkedMapOf<String, List<String>>()
        val inferredRequirements = mutableListOf<String>()
        val productionFunctions = mutableSetOf<String>()

        val parsedModules = linkedMapOf<String, PyModule>()
        for ((fileName, source) in workspaceFiles) {
            if (!fileName.endsWith(".py")) continue
            try {
                val mod = PyParser(PyLexer(source, fileName).tokenize(), fileName).parseModule()
                parsedModules[fileName] = mod
            } catch (_: Exception) {
                // Keep partial understanding even when a file has syntax errors
            }
        }

        for ((fileName, mod) in parsedModules) {
            val fileImports = mutableListOf<String>()
            for (stmt in mod.statements) {
                when (stmt) {
                    is PyStmt.ImportStmt -> fileImports.add(stmt.moduleName)
                    is PyStmt.FromImportStmt -> fileImports.add("${stmt.moduleName}: ${stmt.names.joinToString { it.first }}")
                    is PyStmt.FunctionDef -> {
                        val calls = collectCalls(stmt.body).distinct()
                        val symbol = FunctionSymbol(
                            fileName = fileName,
                            name = stmt.name,
                            params = stmt.params.map { it.name },
                            line = stmt.line,
                            calls = calls
                        )
                        functions.add(symbol)
                        if (!fileName.startsWith("test_") && !stmt.name.startsWith("test_")) {
                            productionFunctions.add(stmt.name)
                        }
                    }
                    else -> {}
                }
            }
            imports[fileName] = fileImports
        }

        // Map each test_* function to the production functions it exercises and infer requirements
        for (fn in functions.filter { it.name.startsWith("test_") }) {
            val targets = fn.calls.filter { it in productionFunctions }
            testToTarget[fn.name] = targets
            val mod = parsedModules[fn.fileName]
            val fnAst = mod?.statements?.filterIsInstance<PyStmt.FunctionDef>()?.firstOrNull { it.name == fn.name }
            val assertCount = fnAst?.body?.count { it is PyStmt.AssertStmt } ?: 0
            val targetLabel = if (targets.isEmpty()) "module behavior" else targets.joinToString(", ")
            inferredRequirements.add("${fn.name} verifies $targetLabel ($assertCount assertion${if (assertCount == 1) "" else "s"})")
        }

        return WorkspaceUnderstanding(
            files = workspaceFiles.keys.toList(),
            imports = imports,
            functions = functions,
            testToTargetFunctions = testToTarget,
            inferredRequirements = inferredRequirements
        )
    }

    private fun collectCalls(stmts: List<PyStmt>): List<String> {
        val out = mutableListOf<String>()
        for (s in stmts) collectStmtCalls(s, out)
        return out
    }

    private fun collectStmtCalls(stmt: PyStmt, out: MutableList<String>) {
        when (stmt) {
            is PyStmt.ExprStmt -> collectExprCalls(stmt.expr, out)
            is PyStmt.ReturnStmt -> stmt.value?.let { collectExprCalls(it, out) }
            is PyStmt.AssertStmt -> {
                collectExprCalls(stmt.condition, out)
                stmt.message?.let { collectExprCalls(it, out) }
            }
            is PyStmt.AssignStmt -> {
                collectExprCalls(stmt.target, out)
                collectExprCalls(stmt.value, out)
            }
            is PyStmt.MultiAssignStmt -> collectExprCalls(stmt.value, out)
            is PyStmt.AugAssignStmt -> {
                collectExprCalls(stmt.target, out)
                collectExprCalls(stmt.value, out)
            }
            is PyStmt.IfStmt -> {
                stmt.branches.forEach { (c, body) ->
                    collectExprCalls(c, out)
                    body.forEach { collectStmtCalls(it, out) }
                }
                stmt.elseBody.forEach { collectStmtCalls(it, out) }
            }
            is PyStmt.ForStmt -> {
                collectExprCalls(stmt.iterable, out)
                stmt.body.forEach { collectStmtCalls(it, out) }
            }
            is PyStmt.WhileStmt -> {
                collectExprCalls(stmt.condition, out)
                stmt.body.forEach { collectStmtCalls(it, out) }
            }
            is PyStmt.TryStmt -> {
                stmt.tryBody.forEach { collectStmtCalls(it, out) }
                stmt.exceptBody.forEach { collectStmtCalls(it, out) }
            }
            is PyStmt.FunctionDef -> stmt.body.forEach { collectStmtCalls(it, out) }
            is PyStmt.ClassDef -> stmt.body.forEach { collectStmtCalls(it, out) }
            is PyStmt.RaiseStmt -> stmt.expr?.let { collectExprCalls(it, out) }
            else -> {}
        }
    }

    private fun collectExprCalls(expr: PyExpr, out: MutableList<String>) {
        when (expr) {
            is PyExpr.CallExpr -> {
                when (val callee = expr.callee) {
                    is PyExpr.NameExpr -> out.add(callee.name)
                    is PyExpr.AttrExpr -> {
                        out.add(callee.attr)
                        collectExprCalls(callee.obj, out)
                    }
                    else -> collectExprCalls(callee, out)
                }
                expr.args.forEach { collectExprCalls(it.value, out) }
            }
            is PyExpr.BinaryExpr -> {
                collectExprCalls(expr.left, out)
                collectExprCalls(expr.right, out)
            }
            is PyExpr.BoolOpExpr -> {
                collectExprCalls(expr.left, out)
                collectExprCalls(expr.right, out)
            }
            is PyExpr.CompareExpr -> {
                collectExprCalls(expr.left, out)
                expr.comparators.forEach { collectExprCalls(it, out) }
            }
            is PyExpr.UnaryExpr -> collectExprCalls(expr.operand, out)
            is PyExpr.AttrExpr -> collectExprCalls(expr.obj, out)
            is PyExpr.SubscriptExpr -> {
                collectExprCalls(expr.obj, out)
                collectExprCalls(expr.index, out)
            }
            is PyExpr.SliceExpr -> {
                collectExprCalls(expr.obj, out)
                expr.start?.let { collectExprCalls(it, out) }
                expr.stop?.let { collectExprCalls(it, out) }
                expr.step?.let { collectExprCalls(it, out) }
            }
            is PyExpr.ListExpr -> expr.elements.forEach { collectExprCalls(it, out) }
            is PyExpr.TupleExpr -> expr.elements.forEach { collectExprCalls(it, out) }
            is PyExpr.SetExpr -> expr.elements.forEach { collectExprCalls(it, out) }
            is PyExpr.DictExpr -> expr.entries.forEach { (k, v) ->
                collectExprCalls(k, out); collectExprCalls(v, out)
            }
            is PyExpr.ListCompExpr -> {
                collectExprCalls(expr.elementExpr, out)
                collectExprCalls(expr.iterable, out)
                expr.condition?.let { collectExprCalls(it, out) }
            }
            is PyExpr.TernaryExpr -> {
                collectExprCalls(expr.thenExpr, out)
                collectExprCalls(expr.condition, out)
                collectExprCalls(expr.elseExpr, out)
            }
            is PyExpr.LambdaExpr -> collectExprCalls(expr.body, out)
            else -> {}
        }
    }
}
