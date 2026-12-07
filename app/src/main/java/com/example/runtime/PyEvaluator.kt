package com.example.runtime

import kotlin.math.floor
import kotlin.math.pow

data class ExecutionResult(
    val success: Boolean,
    val stdout: String,
    val stderr: String,
    val durationMs: Long,
    val stepsExecuted: Int = 0,
    val errorType: String? = null,
    val errorFile: String? = null,
    val errorLine: Int? = null,
    val errorMessage: String? = null,
    val lastExprValue: String? = null
)

data class TestCaseResult(
    val name: String,
    val passed: Boolean,
    val durationMs: Long,
    val stepsExecuted: Int = 0,
    val errorType: String? = null,
    val errorFile: String? = null,
    val errorLine: Int? = null,
    val errorMessage: String? = null,
    val expected: String? = null,
    val actual: String? = null,
    val callStack: List<String> = emptyList()
)

data class TestSuiteResult(
    val testFileName: String,
    val tests: List<TestCaseResult>,
    val stdout: String,
    val syntaxError: String? = null,
    val syntaxErrorFile: String? = null,
    val syntaxErrorLine: Int? = null,
    val totalDurationMs: Long,
    val totalStepsExecuted: Int = 0
) {
    val passedCount: Int get() = tests.count { it.passed }
    val totalCount: Int get() = tests.size
    val allPassed: Boolean get() = syntaxError == null && tests.isNotEmpty() && passedCount == totalCount
}

private class ReturnSignal(val value: PyValue) : RuntimeException()
private class BreakSignal : RuntimeException()
private class ContinueSignal : RuntimeException()

class PyEvaluator(
    private val workspaceFiles: Map<String, String>,
    private val maxSteps: Int = 25_000
) {
    companion object {
        val BLOCKED_MODULES = setOf(
            "os", "sys", "subprocess", "socket", "http", "urllib",
            "shutil", "pathlib", "ctypes", "importlib", "builtins", "io", "pickle"
        )
        val BLOCKED_BUILTINS = setOf("open", "eval", "exec", "compile", "__import__", "input")
    }

    val stdout = StringBuilder()
    private var steps = 0
    private var totalSteps = 0
    private val stdlib = PyValueOps.buildStdlibModules()
    private val loadedModules = mutableMapOf<String, PyValue.PyModuleVal>()
    private val callStack = ArrayDeque<String>()

    private fun tick(fileName: String, line: Int) {
        steps++
        totalSteps++
        if (steps > maxSteps) {
            throw PyRuntimeException(
                errorType = "InfiniteLoopError",
                fileName = fileName,
                line = line,
                message = "Execution step limit ($maxSteps) exceeded — possible infinite loop",
                callStack = callStack.toList()
            )
        }
    }

    fun createRootEnv(): PyEnv {
        val env = PyEnv()
        val builtins = PyValueOps.buildBuiltins(stdout) { fn, args, kwargs, file, line ->
            invokeCallable(fn, args, kwargs, file, line)
        }
        builtins.forEach { (k, v) -> env.setLocal(k, v) }
        BLOCKED_BUILTINS.forEach { blockedName ->
            env.setLocal(
                blockedName,
                PyValue.PyBuiltin(blockedName) { _, _, file, line ->
                    throw PyRuntimeException(
                        errorType = "SecurityError",
                        fileName = file,
                        line = line,
                        message = "Sandbox blocked unauthorized builtin '$blockedName()'",
                        callStack = callStack.toList()
                    )
                }
            )
        }
        env.setLocal("__name__", PyValue.PyStr("__main__"))
        return env
    }

    fun executeSource(source: String, fileName: String = "<script>", env: PyEnv = createRootEnv()): ExecutionResult {
        val start = System.currentTimeMillis()
        steps = 0
        totalSteps = 0
        return try {
            val tokens = PyLexer(source, fileName).tokenize()
            val module = PyParser(tokens, fileName).parseModule()
            var lastVal: PyValue? = null
            for (stmt in module.statements) {
                lastVal = execStmt(stmt, env, fileName)
            }
            ExecutionResult(
                success = true,
                stdout = stdout.toString(),
                stderr = "",
                durationMs = (System.currentTimeMillis() - start).coerceAtLeast(1),
                stepsExecuted = totalSteps,
                lastExprValue = if (lastVal != null && lastVal != PyValue.PyNone) lastVal.repr() else null
            )
        } catch (e: PySyntaxException) {
            ExecutionResult(
                success = false,
                stdout = stdout.toString(),
                stderr = e.message,
                durationMs = (System.currentTimeMillis() - start).coerceAtLeast(1),
                stepsExecuted = totalSteps,
                errorType = "SyntaxError",
                errorFile = e.fileName,
                errorLine = e.line,
                errorMessage = e.message
            )
        } catch (e: PyRuntimeException) {
            ExecutionResult(
                success = false,
                stdout = stdout.toString(),
                stderr = "${e.errorType} in ${e.fileName}:${e.line}: ${e.message}",
                durationMs = (System.currentTimeMillis() - start).coerceAtLeast(1),
                stepsExecuted = totalSteps,
                errorType = e.errorType,
                errorFile = e.fileName,
                errorLine = e.line,
                errorMessage = e.message
            )
        }
    }

    fun runTestSuite(testFileName: String): TestSuiteResult {
        val suiteStart = System.currentTimeMillis()
        val testSource = workspaceFiles[testFileName]
            ?: return TestSuiteResult(
                testFileName = testFileName,
                tests = emptyList(),
                stdout = "",
                syntaxError = "Test file '$testFileName' not found in workspace",
                syntaxErrorFile = testFileName,
                syntaxErrorLine = 1,
                totalDurationMs = 1
            )

        // First syntax-check every .py file in the workspace (Compile / Syntax Verification Gate)
        for ((name, content) in workspaceFiles) {
            if (!name.endsWith(".py")) continue
            try {
                val toks = PyLexer(content, name).tokenize()
                PyParser(toks, name).parseModule()
            } catch (e: PySyntaxException) {
                return TestSuiteResult(
                    testFileName = testFileName,
                    tests = emptyList(),
                    stdout = "",
                    syntaxError = e.message,
                    syntaxErrorFile = e.fileName,
                    syntaxErrorLine = e.line,
                    totalDurationMs = (System.currentTimeMillis() - suiteStart).coerceAtLeast(1)
                )
            }
        }

        val env = createRootEnv()
        env.setLocal("__name__", PyValue.PyStr(testFileName.removeSuffix(".py")))
        try {
            val module = PyParser(PyLexer(testSource, testFileName).tokenize(), testFileName).parseModule()
            for (stmt in module.statements) {
                execStmt(stmt, env, testFileName)
            }
        } catch (e: PySyntaxException) {
            return TestSuiteResult(
                testFileName = testFileName,
                tests = emptyList(),
                stdout = stdout.toString(),
                syntaxError = e.message,
                syntaxErrorFile = e.fileName,
                syntaxErrorLine = e.line,
                totalDurationMs = (System.currentTimeMillis() - suiteStart).coerceAtLeast(1)
            )
        } catch (e: PyRuntimeException) {
            return TestSuiteResult(
                testFileName = testFileName,
                tests = listOf(
                    TestCaseResult(
                        name = "module_import",
                        passed = false,
                        durationMs = 1,
                        errorType = e.errorType,
                        errorFile = e.fileName,
                        errorLine = e.line,
                        errorMessage = e.message,
                        callStack = e.callStack
                    )
                ),
                stdout = stdout.toString(),
                totalDurationMs = (System.currentTimeMillis() - suiteStart).coerceAtLeast(1)
            )
        }

        val testFunctions = env.values.entries
            .filter { (k, v) -> k.startsWith("test_") && v is PyValue.PyFunction }
            .map { it.key to (it.value as PyValue.PyFunction) }

        val results = mutableListOf<TestCaseResult>()
        for ((testName, fn) in testFunctions) {
            val tStart = System.currentTimeMillis()
            steps = 0
            callStack.clear()
            try {
                invokeCallable(fn, emptyList(), emptyMap(), testFileName, fn.body.firstOrNull()?.line ?: 1)
                results.add(
                    TestCaseResult(
                        name = testName,
                        passed = true,
                        durationMs = (System.currentTimeMillis() - tStart).coerceAtLeast(1),
                        stepsExecuted = steps
                    )
                )
            } catch (e: PyRuntimeException) {
                results.add(
                    TestCaseResult(
                        name = testName,
                        passed = false,
                        durationMs = (System.currentTimeMillis() - tStart).coerceAtLeast(1),
                        stepsExecuted = steps,
                        errorType = e.errorType,
                        errorFile = e.fileName,
                        errorLine = e.line,
                        errorMessage = e.message,
                        expected = e.expected,
                        actual = e.actual,
                        callStack = e.callStack
                    )
                )
            }
        }

        return TestSuiteResult(
            testFileName = testFileName,
            tests = results,
            stdout = stdout.toString(),
            totalDurationMs = (System.currentTimeMillis() - suiteStart).coerceAtLeast(1),
            totalStepsExecuted = totalSteps
        )
    }

    private fun loadModule(moduleName: String, fileName: String, line: Int): PyValue.PyModuleVal {
        val rootMod = moduleName.substringBefore(".")
        if (rootMod in BLOCKED_MODULES) {
            throw PyRuntimeException(
                errorType = "SecurityError",
                fileName = fileName,
                line = line,
                message = "Sandbox blocked unauthorized module import '$moduleName'",
                callStack = callStack.toList()
            )
        }
        stdlib[moduleName]?.let { return it }
        loadedModules[moduleName]?.let { return it }
        val targetFile = "$moduleName.py"
        val source = workspaceFiles[targetFile]
            ?: throw PyRuntimeException("ModuleNotFoundError", fileName, line, "No module named '$moduleName'", callStack = callStack.toList())
        val modEnv = createRootEnv()
        modEnv.setLocal("__name__", PyValue.PyStr(moduleName))
        val parsed = PyParser(PyLexer(source, targetFile).tokenize(), targetFile).parseModule()
        for (stmt in parsed.statements) {
            execStmt(stmt, modEnv, targetFile)
        }
        val modVal = PyValue.PyModuleVal(moduleName, LinkedHashMap(modEnv.values))
        loadedModules[moduleName] = modVal
        return modVal
    }

    private fun execStmt(stmt: PyStmt, env: PyEnv, fileName: String): PyValue? {
        tick(fileName, stmt.line)
        when (stmt) {
            is PyStmt.PassStmt -> return null
            is PyStmt.BreakStmt -> throw BreakSignal()
            is PyStmt.ContinueStmt -> throw ContinueSignal()
            is PyStmt.ExprStmt -> return evalExpr(stmt.expr, env, fileName)
            is PyStmt.ReturnStmt -> {
                val v = stmt.value?.let { evalExpr(it, env, fileName) } ?: PyValue.PyNone
                throw ReturnSignal(v)
            }
            is PyStmt.RaiseStmt -> {
                val msg = stmt.expr?.let { evalExpr(it, env, fileName).display() } ?: "Raised exception"
                val errType = msg.substringBefore(":").takeIf { it.endsWith("Error") } ?: "RuntimeError"
                throw PyRuntimeException(errType, fileName, stmt.line, msg, callStack = callStack.toList())
            }
            is PyStmt.AssertStmt -> {
                val cond = stmt.condition
                // Extract rich expected vs actual when assertion is `assert actual == expected`
                if (cond is PyExpr.CompareExpr && cond.ops.size == 1 && cond.ops[0] == "==") {
                    val leftVal = evalExpr(cond.left, env, fileName)
                    val rightVal = evalExpr(cond.comparators[0], env, fileName)
                    if (!PyValueOps.pyEquals(leftVal, rightVal)) {
                        val customMsg = stmt.message?.let { evalExpr(it, env, fileName).display() }
                        val msg = customMsg ?: "Expected ${rightVal.repr()} but got ${leftVal.repr()}"
                        throw PyRuntimeException(
                            errorType = "AssertionError",
                            fileName = fileName,
                            line = stmt.line,
                            message = msg,
                            expected = rightVal.repr(),
                            actual = leftVal.repr(),
                            callStack = callStack.toList()
                        )
                    }
                } else {
                    val v = evalExpr(cond, env, fileName)
                    if (!v.isTruthy()) {
                        val customMsg = stmt.message?.let { evalExpr(it, env, fileName).display() }
                        throw PyRuntimeException(
                            errorType = "AssertionError",
                            fileName = fileName,
                            line = stmt.line,
                            message = customMsg ?: "Assertion failed at line ${stmt.line}",
                            expected = "True",
                            actual = v.repr(),
                            callStack = callStack.toList()
                        )
                    }
                }
                return null
            }
            is PyStmt.FunctionDef -> {
                val fn = PyValue.PyFunction(stmt.name, stmt.params, stmt.body, env, fileName)
                env.setLocal(stmt.name, fn)
                return null
            }
            is PyStmt.ClassDef -> {
                val classEnv = PyEnv(env)
                for (s in stmt.body) execStmt(s, classEnv, fileName)
                env.setLocal(stmt.name, PyValue.PyClassVal(stmt.name, classEnv.values))
                return null
            }
            is PyStmt.ImportStmt -> {
                val mod = loadModule(stmt.moduleName, fileName, stmt.line)
                env.setLocal(stmt.alias ?: stmt.moduleName, mod)
                return null
            }
            is PyStmt.FromImportStmt -> {
                val mod = loadModule(stmt.moduleName, fileName, stmt.line)
                for ((name, alias) in stmt.names) {
                    if (name == "*") {
                        mod.attrs.forEach { (k, v) -> if (!k.startsWith("_")) env.setLocal(k, v) }
                    } else {
                        val v = mod.attrs[name]
                            ?: throw PyRuntimeException(
                                "ImportError",
                                fileName,
                                stmt.line,
                                "Cannot import name '$name' from '${stmt.moduleName}'",
                                callStack = callStack.toList()
                            )
                        env.setLocal(alias ?: name, v)
                    }
                }
                return null
            }
            is PyStmt.AssignStmt -> {
                val rhs = evalExpr(stmt.value, env, fileName)
                assignTarget(stmt.target, rhs, env, fileName, stmt.line)
                return null
            }
            is PyStmt.MultiAssignStmt -> {
                val rhs = evalExpr(stmt.value, env, fileName)
                val items = PyValueOps.toIterable(rhs, fileName, stmt.line)
                if (items.size != stmt.targets.size) {
                    throw PyRuntimeException("ValueError", fileName, stmt.line, "Cannot unpack ${items.size} values into ${stmt.targets.size} targets")
                }
                stmt.targets.forEachIndexed { i, name -> env.setLocal(name, items[i]) }
                return null
            }
            is PyStmt.AugAssignStmt -> {
                val cur = evalExpr(stmt.target, env, fileName)
                val rhs = evalExpr(stmt.value, env, fileName)
                val updated = evalBinary(cur, stmt.op, rhs, fileName, stmt.line)
                assignTarget(stmt.target, updated, env, fileName, stmt.line)
                return null
            }
            is PyStmt.IfStmt -> {
                for ((cond, body) in stmt.branches) {
                    if (evalExpr(cond, env, fileName).isTruthy()) {
                        for (s in body) execStmt(s, env, fileName)
                        return null
                    }
                }
                for (s in stmt.elseBody) execStmt(s, env, fileName)
                return null
            }
            is PyStmt.ForStmt -> {
                val items = PyValueOps.toIterable(evalExpr(stmt.iterable, env, fileName), fileName, stmt.line)
                for (item in items) {
                    tick(fileName, stmt.line)
                    if (stmt.targets.size == 1) {
                        env.setLocal(stmt.targets[0], item)
                    } else {
                        val parts = PyValueOps.toIterable(item, fileName, stmt.line)
                        stmt.targets.forEachIndexed { idx, name -> env.setLocal(name, parts[idx]) }
                    }
                    try {
                        for (s in stmt.body) execStmt(s, env, fileName)
                    } catch (_: BreakSignal) {
                        break
                    } catch (_: ContinueSignal) {
                        continue
                    }
                }
                return null
            }
            is PyStmt.WhileStmt -> {
                while (evalExpr(stmt.condition, env, fileName).isTruthy()) {
                    tick(fileName, stmt.line)
                    try {
                        for (s in stmt.body) execStmt(s, env, fileName)
                    } catch (_: BreakSignal) {
                        break
                    } catch (_: ContinueSignal) {
                        continue
                    }
                }
                return null
            }
            is PyStmt.TryStmt -> {
                try {
                    for (s in stmt.tryBody) execStmt(s, env, fileName)
                } catch (e: PyRuntimeException) {
                    val matches = stmt.exceptType == null || stmt.exceptType == "Exception" || stmt.exceptType == e.errorType
                    if (!matches) throw e
                    if (stmt.exceptVar != null) {
                        env.setLocal(stmt.exceptVar, PyValue.PyStr(e.message))
                    }
                    for (s in stmt.exceptBody) execStmt(s, env, fileName)
                }
                return null
            }
        }
    }

    private fun assignTarget(target: PyExpr, value: PyValue, env: PyEnv, fileName: String, line: Int) {
        when (target) {
            is PyExpr.NameExpr -> env.setLocal(target.name, value)
            is PyExpr.SubscriptExpr -> {
                val container = evalExpr(target.obj, env, fileName)
                val key = evalExpr(target.index, env, fileName)
                when (container) {
                    is PyValue.PyDict -> container.entries[key] = value
                    is PyValue.PyList -> {
                        var idx = (key as PyValue.PyInt).value.toInt()
                        if (idx < 0) idx += container.items.size
                        container.items[idx] = value
                    }
                    else -> throw PyRuntimeException("TypeError", fileName, line, "Object does not support item assignment")
                }
            }
            is PyExpr.AttrExpr -> {
                val obj = evalExpr(target.obj, env, fileName)
                if (obj is PyValue.PyInstance) obj.fields[target.attr] = value
                else throw PyRuntimeException("AttributeError", fileName, line, "Cannot set attribute '${target.attr}'")
            }
            else -> throw PyRuntimeException("SyntaxError", fileName, line, "Invalid assignment target")
        }
    }

    private fun evalExpr(expr: PyExpr, env: PyEnv, fileName: String): PyValue {
        tick(fileName, expr.line)
        return when (expr) {
            is PyExpr.IntLit -> PyValue.PyInt(expr.value)
            is PyExpr.FloatLit -> PyValue.PyFloat(expr.value)
            is PyExpr.StrLit -> PyValue.PyStr(expr.value)
            is PyExpr.FStrLit -> PyValue.PyStr(evalFString(expr.template, env, fileName, expr.line))
            is PyExpr.BoolLit -> PyValue.PyBool(expr.value)
            is PyExpr.NoneLit -> PyValue.PyNone
            is PyExpr.NameExpr -> env.get(expr.name)
                ?: throw PyRuntimeException("NameError", fileName, expr.line, "name '${expr.name}' is not defined", callStack = callStack.toList())
            is PyExpr.ListExpr -> PyValue.PyList(expr.elements.map { evalExpr(it, env, fileName) }.toMutableList())
            is PyExpr.TupleExpr -> PyValue.PyTuple(expr.elements.map { evalExpr(it, env, fileName) })
            is PyExpr.SetExpr -> PyValue.PySet(LinkedHashSet(expr.elements.map { evalExpr(it, env, fileName) }))
            is PyExpr.DictExpr -> {
                val map = LinkedHashMap<PyValue, PyValue>()
                for ((k, v) in expr.entries) {
                    map[evalExpr(k, env, fileName)] = evalExpr(v, env, fileName)
                }
                PyValue.PyDict(map)
            }
            is PyExpr.ListCompExpr -> {
                val items = PyValueOps.toIterable(evalExpr(expr.iterable, env, fileName), fileName, expr.line)
                val out = mutableListOf<PyValue>()
                val compEnv = PyEnv(env)
                for (item in items) {
                    if (expr.targets.size == 1) compEnv.setLocal(expr.targets[0], item)
                    else {
                        val parts = PyValueOps.toIterable(item, fileName, expr.line)
                        expr.targets.forEachIndexed { idx, name -> compEnv.setLocal(name, parts[idx]) }
                    }
                    if (expr.condition == null || evalExpr(expr.condition, compEnv, fileName).isTruthy()) {
                        out.add(evalExpr(expr.elementExpr, compEnv, fileName))
                    }
                }
                PyValue.PyList(out)
            }
            is PyExpr.UnaryExpr -> {
                val v = evalExpr(expr.operand, env, fileName)
                when (expr.op) {
                    "not" -> PyValue.PyBool(!v.isTruthy())
                    "-" -> when (v) {
                        is PyValue.PyInt -> PyValue.PyInt(-v.value)
                        is PyValue.PyFloat -> PyValue.PyFloat(-v.value)
                        else -> throw PyRuntimeException("TypeError", fileName, expr.line, "bad operand type for unary -")
                    }
                    "+" -> v
                    else -> throw PyRuntimeException("SyntaxError", fileName, expr.line, "Unknown unary op ${expr.op}")
                }
            }
            is PyExpr.BoolOpExpr -> {
                val left = evalExpr(expr.left, env, fileName)
                when (expr.op) {
                    "and" -> if (!left.isTruthy()) left else evalExpr(expr.right, env, fileName)
                    "or" -> if (left.isTruthy()) left else evalExpr(expr.right, env, fileName)
                    else -> left
                }
            }
            is PyExpr.BinaryExpr -> {
                val l = evalExpr(expr.left, env, fileName)
                val r = evalExpr(expr.right, env, fileName)
                evalBinary(l, expr.op, r, fileName, expr.line)
            }
            is PyExpr.CompareExpr -> {
                var leftVal = evalExpr(expr.left, env, fileName)
                for (i in expr.ops.indices) {
                    val rightVal = evalExpr(expr.comparators[i], env, fileName)
                    val ok = when (val op = expr.ops[i]) {
                        "==" -> PyValueOps.pyEquals(leftVal, rightVal)
                        "!=" -> !PyValueOps.pyEquals(leftVal, rightVal)
                        "<" -> PyValueOps.compare(leftVal, rightVal, fileName, expr.line) < 0
                        "<=" -> PyValueOps.compare(leftVal, rightVal, fileName, expr.line) <= 0
                        ">" -> PyValueOps.compare(leftVal, rightVal, fileName, expr.line) > 0
                        ">=" -> PyValueOps.compare(leftVal, rightVal, fileName, expr.line) >= 0
                        "is" -> leftVal === rightVal || (leftVal is PyValue.PyNone && rightVal is PyValue.PyNone) || (leftVal is PyValue.PyBool && rightVal is PyValue.PyBool && leftVal.value == rightVal.value)
                        "is not" -> !(leftVal === rightVal || (leftVal is PyValue.PyNone && rightVal is PyValue.PyNone))
                        "in" -> containsOp(leftVal, rightVal, fileName, expr.line)
                        "not in" -> !containsOp(leftVal, rightVal, fileName, expr.line)
                        else -> throw PyRuntimeException("RuntimeError", fileName, expr.line, "Unknown op $op")
                    }
                    if (!ok) return PyValue.PyBool(false)
                    leftVal = rightVal
                }
                PyValue.PyBool(true)
            }
            is PyExpr.TernaryExpr -> {
                if (evalExpr(expr.condition, env, fileName).isTruthy()) evalExpr(expr.thenExpr, env, fileName)
                else evalExpr(expr.elseExpr, env, fileName)
            }
            is PyExpr.LambdaExpr -> PyValue.PyFunction(
                name = "<lambda>",
                params = expr.params.map { ParamDef(it) },
                body = emptyList(),
                closure = env,
                fileName = fileName,
                exprBody = expr.body
            )
            is PyExpr.AttrExpr -> {
                val obj = evalExpr(expr.obj, env, fileName)
                getAttribute(obj, expr.attr, fileName, expr.line)
            }
            is PyExpr.SubscriptExpr -> {
                val obj = evalExpr(expr.obj, env, fileName)
                val idx = evalExpr(expr.index, env, fileName)
                evalSubscript(obj, idx, fileName, expr.line)
            }
            is PyExpr.SliceExpr -> {
                val obj = evalExpr(expr.obj, env, fileName)
                val start = expr.start?.let { (evalExpr(it, env, fileName) as PyValue.PyInt).value.toInt() }
                val stop = expr.stop?.let { (evalExpr(it, env, fileName) as PyValue.PyInt).value.toInt() }
                val step = expr.step?.let { (evalExpr(it, env, fileName) as PyValue.PyInt).value.toInt() } ?: 1
                evalSlice(obj, start, stop, step, fileName, expr.line)
            }
            is PyExpr.CallExpr -> {
                val callee = evalExpr(expr.callee, env, fileName)
                val posArgs = mutableListOf<PyValue>()
                val kwArgs = linkedMapOf<String, PyValue>()
                for (arg in expr.args) {
                    val v = evalExpr(arg.value, env, fileName)
                    if (arg.name != null) kwArgs[arg.name] = v else posArgs.add(v)
                }
                invokeCallable(callee, posArgs, kwArgs, fileName, expr.line)
            }
        }
    }

    private fun evalFString(template: String, env: PyEnv, fileName: String, line: Int): String {
        val sb = StringBuilder()
        var i = 0
        while (i < template.length) {
            if (template[i] == '{') {
                val close = template.indexOf('}', i + 1)
                if (close > i) {
                    val inner = template.substring(i + 1, close)
                    val parsed = PyParser(PyLexer(inner, fileName).tokenize(), fileName).parseExpr()
                    sb.append(evalExpr(parsed, env, fileName).display())
                    i = close + 1
                    continue
                }
            }
            sb.append(template[i])
            i++
        }
        return sb.toString()
    }

    private fun evalBinary(l: PyValue, op: String, r: PyValue, fileName: String, line: Int): PyValue {
        if (op == "+" && l is PyValue.PyStr && r is PyValue.PyStr) return PyValue.PyStr(l.value + r.value)
        if (op == "+" && l is PyValue.PyList && r is PyValue.PyList) return PyValue.PyList((l.items + r.items).toMutableList())
        if (op == "*" && l is PyValue.PyStr && r is PyValue.PyInt) return PyValue.PyStr(l.value.repeat(r.value.toInt().coerceAtLeast(0)))
        val bothInt = l is PyValue.PyInt && r is PyValue.PyInt
        val ld = PyValueOps.toDouble(l, fileName, line)
        val rd = PyValueOps.toDouble(r, fileName, line)
        return when (op) {
            "+" -> if (bothInt) PyValue.PyInt((l as PyValue.PyInt).value + (r as PyValue.PyInt).value) else PyValue.PyFloat(ld + rd)
            "-" -> if (bothInt) PyValue.PyInt((l as PyValue.PyInt).value - (r as PyValue.PyInt).value) else PyValue.PyFloat(ld - rd)
            "*" -> if (bothInt) PyValue.PyInt((l as PyValue.PyInt).value * (r as PyValue.PyInt).value) else PyValue.PyFloat(ld * rd)
            "/" -> {
                if (rd == 0.0) throw PyRuntimeException("ZeroDivisionError", fileName, line, "division by zero", callStack = callStack.toList())
                PyValue.PyFloat(ld / rd)
            }
            "//" -> {
                if (rd == 0.0) throw PyRuntimeException("ZeroDivisionError", fileName, line, "integer division or modulo by zero", callStack = callStack.toList())
                if (bothInt) PyValue.PyInt(Math.floorDiv((l as PyValue.PyInt).value, (r as PyValue.PyInt).value))
                else PyValue.PyFloat(floor(ld / rd))
            }
            "%" -> {
                if (rd == 0.0) throw PyRuntimeException("ZeroDivisionError", fileName, line, "modulo by zero", callStack = callStack.toList())
                if (bothInt) PyValue.PyInt(Math.floorMod((l as PyValue.PyInt).value, (r as PyValue.PyInt).value))
                else PyValue.PyFloat(ld % rd)
            }
            "**" -> if (bothInt && (r as PyValue.PyInt).value >= 0) PyValue.PyInt(ld.pow(rd).toLong()) else PyValue.PyFloat(ld.pow(rd))
            else -> throw PyRuntimeException("TypeError", fileName, line, "Unsupported operator $op")
        }
    }

    private fun containsOp(needle: PyValue, haystack: PyValue, fileName: String, line: Int): Boolean = when (haystack) {
        is PyValue.PyStr -> (needle as? PyValue.PyStr)?.let { haystack.value.contains(it.value) } ?: false
        is PyValue.PyList -> haystack.items.any { PyValueOps.pyEquals(it, needle) }
        is PyValue.PyTuple -> haystack.items.any { PyValueOps.pyEquals(it, needle) }
        is PyValue.PySet -> haystack.items.any { PyValueOps.pyEquals(it, needle) }
        is PyValue.PyDict -> haystack.entries.keys.any { PyValueOps.pyEquals(it, needle) }
        else -> throw PyRuntimeException("TypeError", fileName, line, "argument is not iterable")
    }

    private fun evalSubscript(obj: PyValue, idx: PyValue, fileName: String, line: Int): PyValue = when (obj) {
        is PyValue.PyDict -> obj.entries[idx]
            ?: throw PyRuntimeException("KeyError", fileName, line, "Key ${idx.repr()} not found", callStack = callStack.toList())
        is PyValue.PyList -> {
            var i = (idx as PyValue.PyInt).value.toInt()
            if (i < 0) i += obj.items.size
            if (i !in obj.items.indices) throw PyRuntimeException("IndexError", fileName, line, "list index out of range", callStack = callStack.toList())
            obj.items[i]
        }
        is PyValue.PyTuple -> {
            var i = (idx as PyValue.PyInt).value.toInt()
            if (i < 0) i += obj.items.size
            if (i !in obj.items.indices) throw PyRuntimeException("IndexError", fileName, line, "tuple index out of range", callStack = callStack.toList())
            obj.items[i]
        }
        is PyValue.PyStr -> {
            var i = (idx as PyValue.PyInt).value.toInt()
            if (i < 0) i += obj.value.length
            if (i !in obj.value.indices) throw PyRuntimeException("IndexError", fileName, line, "string index out of range", callStack = callStack.toList())
            PyValue.PyStr(obj.value[i].toString())
        }
        else -> throw PyRuntimeException("TypeError", fileName, line, "object is not subscriptable")
    }

    private fun evalSlice(obj: PyValue, start: Int?, stop: Int?, step: Int, fileName: String, line: Int): PyValue {
        if (step == 0) throw PyRuntimeException("ValueError", fileName, line, "slice step cannot be zero")
        fun <T> sliceList(list: List<T>): List<T> {
            val n = list.size
            val s = (start ?: if (step > 0) 0 else n - 1).let { if (it < 0) (it + n).coerceAtLeast(if (step > 0) 0 else -1) else it.coerceAtMost(n) }
            val e = (stop ?: if (step > 0) n else -1).let { if (it < 0 && stop != null) (it + n).coerceAtLeast(-1) else it.coerceAtMost(n) }
            val out = mutableListOf<T>()
            var idx = s
            while ((step > 0 && idx < e) || (step < 0 && idx > e)) {
                if (idx in list.indices) out.add(list[idx])
                idx += step
            }
            return out
        }
        return when (obj) {
            is PyValue.PyList -> PyValue.PyList(sliceList(obj.items).toMutableList())
            is PyValue.PyTuple -> PyValue.PyTuple(sliceList(obj.items))
            is PyValue.PyStr -> PyValue.PyStr(sliceList(obj.value.toList()).joinToString(""))
            else -> throw PyRuntimeException("TypeError", fileName, line, "object is not sliceable")
        }
    }

    private fun getAttribute(obj: PyValue, attr: String, fileName: String, line: Int): PyValue {
        return when (obj) {
            is PyValue.PyModuleVal -> obj.attrs[attr]
                ?: throw PyRuntimeException("AttributeError", fileName, line, "module '${obj.name}' has no attribute '$attr'")
            is PyValue.PyInstance -> obj.fields[attr] ?: obj.klass.methods[attr]?.let { method ->
                if (method is PyValue.PyFunction) {
                    PyValue.PyBuiltin("${obj.klass.name}.$attr") { args, kwargs, f, l ->
                        invokeCallable(method, listOf(obj) + args, kwargs, f, l)
                    }
                } else method
            } ?: throw PyRuntimeException("AttributeError", fileName, line, "'${obj.klass.name}' has no attribute '$attr'")
            is PyValue.PyStr -> getStringMethod(obj.value, attr, fileName, line)
            is PyValue.PyList -> getListMethod(obj, attr, fileName, line)
            is PyValue.PyDict -> getDictMethod(obj, attr, fileName, line)
            is PyValue.PySet -> getSetMethod(obj, attr, fileName, line)
            else -> throw PyRuntimeException("AttributeError", fileName, line, "object ${obj.repr()} has no attribute '$attr'")
        }
    }

    private fun getStringMethod(s: String, attr: String, fileName: String, line: Int): PyValue = when (attr) {
        "split" -> PyValue.PyBuiltin("str.split") { args, _, _, _ ->
            if (args.isEmpty() || args[0] is PyValue.PyNone) {
                val trimmed = s.trim()
                if (trimmed.isEmpty()) PyValue.PyList(mutableListOf())
                else PyValue.PyList(trimmed.split(Regex("\\s+")).map { PyValue.PyStr(it) }.toMutableList())
            } else {
                val sep = (args[0] as PyValue.PyStr).value
                PyValue.PyList(s.split(sep).map { PyValue.PyStr(it) }.toMutableList())
            }
        }
        "splitlines" -> PyValue.PyBuiltin("str.splitlines") { _, _, _, _ ->
            if (s.isEmpty()) PyValue.PyList(mutableListOf())
            else PyValue.PyList(s.removeSuffix("\n").split("\n").map { PyValue.PyStr(it.removeSuffix("\r")) }.toMutableList())
        }
        "strip" -> PyValue.PyBuiltin("str.strip") { args, _, _, _ ->
            val chars = (args.firstOrNull() as? PyValue.PyStr)?.value
            PyValue.PyStr(if (chars == null) s.trim() else s.trim { it in chars })
        }
        "lstrip" -> PyValue.PyBuiltin("str.lstrip") { args, _, _, _ ->
            val chars = (args.firstOrNull() as? PyValue.PyStr)?.value
            PyValue.PyStr(if (chars == null) s.trimStart() else s.trimStart { it in chars })
        }
        "rstrip" -> PyValue.PyBuiltin("str.rstrip") { args, _, _, _ ->
            val chars = (args.firstOrNull() as? PyValue.PyStr)?.value
            PyValue.PyStr(if (chars == null) s.trimEnd() else s.trimEnd { it in chars })
        }
        "lower" -> PyValue.PyBuiltin("str.lower") { _, _, _, _ -> PyValue.PyStr(s.lowercase()) }
        "upper" -> PyValue.PyBuiltin("str.upper") { _, _, _, _ -> PyValue.PyStr(s.uppercase()) }
        "replace" -> PyValue.PyBuiltin("str.replace") { args, _, _, _ ->
            PyValue.PyStr(s.replace((args[0] as PyValue.PyStr).value, (args[1] as PyValue.PyStr).value))
        }
        "join" -> PyValue.PyBuiltin("str.join") { args, _, f, l ->
            val parts = PyValueOps.toIterable(args[0], f, l).map { (it as PyValue.PyStr).value }
            PyValue.PyStr(parts.joinToString(s))
        }
        "startswith" -> PyValue.PyBuiltin("str.startswith") { args, _, _, _ ->
            PyValue.PyBool(s.startsWith((args[0] as PyValue.PyStr).value))
        }
        "endswith" -> PyValue.PyBuiltin("str.endswith") { args, _, _, _ ->
            PyValue.PyBool(s.endsWith((args[0] as PyValue.PyStr).value))
        }
        "isdigit" -> PyValue.PyBuiltin("str.isdigit") { _, _, _, _ -> PyValue.PyBool(s.isNotEmpty() && s.all { it.isDigit() }) }
        "isalpha" -> PyValue.PyBuiltin("str.isalpha") { _, _, _, _ -> PyValue.PyBool(s.isNotEmpty() && s.all { it.isLetter() }) }
        "isalnum" -> PyValue.PyBuiltin("str.isalnum") { _, _, _, _ -> PyValue.PyBool(s.isNotEmpty() && s.all { it.isLetterOrDigit() }) }
        "count" -> PyValue.PyBuiltin("str.count") { args, _, _, _ ->
            val sub = (args[0] as PyValue.PyStr).value
            if (sub.isEmpty()) PyValue.PyInt((s.length + 1).toLong())
            else {
                var idx = 0; var c = 0L
                while (true) {
                    val found = s.indexOf(sub, idx)
                    if (found < 0) break
                    c++; idx = found + sub.length
                }
                PyValue.PyInt(c)
            }
        }
        else -> throw PyRuntimeException("AttributeError", fileName, line, "'str' object has no attribute '$attr'")
    }

    private fun getListMethod(list: PyValue.PyList, attr: String, fileName: String, line: Int): PyValue = when (attr) {
        "append" -> PyValue.PyBuiltin("list.append") { args, _, _, _ -> list.items.add(args[0]); PyValue.PyNone }
        "extend" -> PyValue.PyBuiltin("list.extend") { args, _, f, l -> list.items.addAll(PyValueOps.toIterable(args[0], f, l)); PyValue.PyNone }
        "pop" -> PyValue.PyBuiltin("list.pop") { args, _, f, l ->
            if (list.items.isEmpty()) throw PyRuntimeException("IndexError", f, l, "pop from empty list")
            val idx = if (args.isEmpty()) list.items.lastIndex else (args[0] as PyValue.PyInt).value.toInt()
            list.items.removeAt(if (idx < 0) idx + list.items.size else idx)
        }
        "copy" -> PyValue.PyBuiltin("list.copy") { _, _, _, _ -> PyValue.PyList(list.items.toMutableList()) }
        else -> throw PyRuntimeException("AttributeError", fileName, line, "'list' object has no attribute '$attr'")
    }

    private fun getDictMethod(dict: PyValue.PyDict, attr: String, fileName: String, line: Int): PyValue = when (attr) {
        "get" -> PyValue.PyBuiltin("dict.get") { args, _, _, _ ->
            dict.entries[args[0]] ?: args.getOrNull(1) ?: PyValue.PyNone
        }
        "keys" -> PyValue.PyBuiltin("dict.keys") { _, _, _, _ -> PyValue.PyList(dict.entries.keys.toMutableList()) }
        "values" -> PyValue.PyBuiltin("dict.values") { _, _, _, _ -> PyValue.PyList(dict.entries.values.toMutableList()) }
        "items" -> PyValue.PyBuiltin("dict.items") { _, _, _, _ ->
            PyValue.PyList(dict.entries.map { (k, v) -> PyValue.PyTuple(listOf(k, v)) }.toMutableList())
        }
        "update" -> PyValue.PyBuiltin("dict.update") { args, _, _, _ ->
            val other = args[0] as PyValue.PyDict
            dict.entries.putAll(other.entries)
            PyValue.PyNone
        }
        else -> throw PyRuntimeException("AttributeError", fileName, line, "'dict' object has no attribute '$attr'")
    }

    private fun getSetMethod(set: PyValue.PySet, attr: String, fileName: String, line: Int): PyValue = when (attr) {
        "add" -> PyValue.PyBuiltin("set.add") { args, _, _, _ -> set.items.add(args[0]); PyValue.PyNone }
        else -> throw PyRuntimeException("AttributeError", fileName, line, "'set' object has no attribute '$attr'")
    }

    private fun invokeCallable(
        callee: PyValue,
        posArgs: List<PyValue>,
        kwArgs: Map<String, PyValue>,
        callFile: String,
        callLine: Int
    ): PyValue {
        return when (callee) {
            is PyValue.PyBuiltin -> callee.fn(posArgs, kwArgs, callFile, callLine)
            is PyValue.PyClassVal -> {
                val instance = PyValue.PyInstance(callee)
                val init = callee.methods["__init__"] as? PyValue.PyFunction
                if (init != null) {
                    invokeCallable(init, listOf(instance) + posArgs, kwArgs, callFile, callLine)
                }
                instance
            }
            is PyValue.PyFunction -> {
                val fnEnv = PyEnv(callee.closure)
                callee.params.forEachIndexed { idx, param ->
                    val bound = when {
                        idx < posArgs.size -> posArgs[idx]
                        kwArgs.containsKey(param.name) -> kwArgs.getValue(param.name)
                        param.defaultExpr != null -> evalExpr(param.defaultExpr, callee.closure, callee.fileName)
                        else -> throw PyRuntimeException(
                            "TypeError",
                            callFile,
                            callLine,
                            "${callee.name}() missing required argument '${param.name}'",
                            callStack = callStack.toList()
                        )
                    }
                    fnEnv.setLocal(param.name, bound)
                }
                callStack.addLast("${callee.fileName}:${callee.name}")
                try {
                    if (callee.exprBody != null) {
                        evalExpr(callee.exprBody, fnEnv, callee.fileName)
                    } else {
                        for (stmt in callee.body) {
                            execStmt(stmt, fnEnv, callee.fileName)
                        }
                        PyValue.PyNone
                    }
                } catch (ret: ReturnSignal) {
                    ret.value
                } finally {
                    if (callStack.isNotEmpty()) callStack.removeLast()
                }
            }
            else -> throw PyRuntimeException("TypeError", callFile, callLine, "'${callee.repr()}' object is not callable", callStack = callStack.toList())
        }
    }
}
