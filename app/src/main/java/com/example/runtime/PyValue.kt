package com.example.runtime

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt

sealed class PyValue {
    open fun isTruthy(): Boolean = true
    open fun display(): String = repr()
    abstract fun repr(): String

    data object PyNone : PyValue() {
        override fun isTruthy() = false
        override fun repr() = "None"
    }

    data class PyBool(val value: Boolean) : PyValue() {
        override fun isTruthy() = value
        override fun repr() = if (value) "True" else "False"
    }

    data class PyInt(val value: Long) : PyValue() {
        override fun isTruthy() = value != 0L
        override fun repr() = value.toString()
    }

    data class PyFloat(val value: Double) : PyValue() {
        override fun isTruthy() = value != 0.0
        override fun repr(): String {
            return if (value == value.toLong().toDouble()) "${value.toLong()}.0" else value.toString()
        }
    }

    data class PyStr(val value: String) : PyValue() {
        override fun isTruthy() = value.isNotEmpty()
        override fun display() = value
        override fun repr() = "\"${value.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t").replace("\"", "\\\"")}\""
    }

    data class PyList(val items: MutableList<PyValue>) : PyValue() {
        override fun isTruthy() = items.isNotEmpty()
        override fun repr() = items.joinToString(prefix = "[", postfix = "]") { it.repr() }
        override fun equals(other: Any?): Boolean = other is PyList && items == other.items
        override fun hashCode(): Int = items.hashCode()
    }

    data class PyTuple(val items: List<PyValue>) : PyValue() {
        override fun isTruthy() = items.isNotEmpty()
        override fun repr() = if (items.size == 1) "(${items[0].repr()},)" else items.joinToString(prefix = "(", postfix = ")") { it.repr() }
    }

    data class PyDict(val entries: LinkedHashMap<PyValue, PyValue>) : PyValue() {
        override fun isTruthy() = entries.isNotEmpty()
        override fun repr() = entries.entries.joinToString(prefix = "{", postfix = "}") { "${it.key.repr()}: ${it.value.repr()}" }
        override fun equals(other: Any?): Boolean = other is PyDict && entries == other.entries
        override fun hashCode(): Int = entries.hashCode()
    }

    data class PySet(val items: LinkedHashSet<PyValue>) : PyValue() {
        override fun isTruthy() = items.isNotEmpty()
        override fun repr() = if (items.isEmpty()) "set()" else items.joinToString(prefix = "{", postfix = "}") { it.repr() }
        override fun equals(other: Any?): Boolean = other is PySet && items == other.items
        override fun hashCode(): Int = items.hashCode()
    }

    data class PyFunction(
        val name: String,
        val params: List<ParamDef>,
        val body: List<PyStmt>,
        val closure: PyEnv,
        val fileName: String,
        val exprBody: PyExpr? = null
    ) : PyValue() {
        override fun repr() = "<function $name>"
    }

    data class PyBuiltin(
        val name: String,
        val fn: (List<PyValue>, Map<String, PyValue>, String, Int) -> PyValue
    ) : PyValue() {
        override fun repr() = "<built-in function $name>"
    }

    data class PyModuleVal(
        val name: String,
        val attrs: MutableMap<String, PyValue>
    ) : PyValue() {
        override fun repr() = "<module '$name'>"
    }

    data class PyClassVal(
        val name: String,
        val methods: MutableMap<String, PyValue>
    ) : PyValue() {
        override fun repr() = "<class '$name'>"
    }

    data class PyInstance(
        val klass: PyClassVal,
        val fields: MutableMap<String, PyValue> = linkedMapOf()
    ) : PyValue() {
        override fun repr() = "<${klass.name} object>"
    }
}

class PyEnv(val parent: PyEnv? = null) {
    val values: MutableMap<String, PyValue> = linkedMapOf()

    fun get(name: String): PyValue? = values[name] ?: parent?.get(name)
    fun setLocal(name: String, value: PyValue) {
        values[name] = value
    }
}

object PyValueOps {
    fun pyEquals(a: PyValue, b: PyValue): Boolean {
        if (a is PyValue.PyInt && b is PyValue.PyFloat) return a.value.toDouble() == b.value
        if (a is PyValue.PyFloat && b is PyValue.PyInt) return a.value == b.value.toDouble()
        if (a is PyValue.PyBool && b is PyValue.PyInt) return (if (a.value) 1L else 0L) == b.value
        if (a is PyValue.PyInt && b is PyValue.PyBool) return a.value == (if (b.value) 1L else 0L)
        return a == b
    }

    fun compare(a: PyValue, b: PyValue, fileName: String, line: Int): Int {
        return when {
            a is PyValue.PyInt && b is PyValue.PyInt -> a.value.compareTo(b.value)
            a is PyValue.PyInt && b is PyValue.PyFloat -> a.value.toDouble().compareTo(b.value)
            a is PyValue.PyFloat && b is PyValue.PyInt -> a.value.compareTo(b.value.toDouble())
            a is PyValue.PyFloat && b is PyValue.PyFloat -> a.value.compareTo(b.value)
            a is PyValue.PyStr && b is PyValue.PyStr -> a.value.compareTo(b.value)
            else -> throw PyRuntimeException("TypeError", fileName, line, "Cannot compare ${a.repr()} and ${b.repr()}")
        }
    }

    fun toIterable(v: PyValue, fileName: String, line: Int): List<PyValue> = when (v) {
        is PyValue.PyList -> v.items.toList()
        is PyValue.PyTuple -> v.items
        is PyValue.PySet -> v.items.toList()
        is PyValue.PyDict -> v.entries.keys.toList()
        is PyValue.PyStr -> v.value.map { PyValue.PyStr(it.toString()) }
        else -> throw PyRuntimeException("TypeError", fileName, line, "'${v.repr()}' object is not iterable")
    }

    fun toDouble(v: PyValue, fileName: String, line: Int): Double = when (v) {
        is PyValue.PyInt -> v.value.toDouble()
        is PyValue.PyFloat -> v.value
        is PyValue.PyBool -> if (v.value) 1.0 else 0.0
        else -> throw PyRuntimeException("TypeError", fileName, line, "Expected number, got ${v.repr()}")
    }

    fun buildStdlibModules(): Map<String, PyValue.PyModuleVal> {
        val reModule = PyValue.PyModuleVal(
            "re",
            linkedMapOf(
                "findall" to PyValue.PyBuiltin("re.findall") { args, _, file, line ->
                    if (args.size < 2) throw PyRuntimeException("TypeError", file, line, "re.findall expects pattern and string")
                    val pattern = (args[0] as? PyValue.PyStr)?.value
                        ?: throw PyRuntimeException("TypeError", file, line, "Pattern must be str")
                    val text = (args[1] as? PyValue.PyStr)?.value
                        ?: throw PyRuntimeException("TypeError", file, line, "Text must be str")
                    val regex = Regex(pattern)
                    val matches = regex.findAll(text).map { m ->
                        if (m.groupValues.size > 2) {
                            PyValue.PyTuple(m.groupValues.drop(1).map { PyValue.PyStr(it) })
                        } else if (m.groupValues.size == 2) {
                            PyValue.PyStr(m.groupValues[1])
                        } else {
                            PyValue.PyStr(m.value)
                        }
                    }.toMutableList()
                    PyValue.PyList(matches)
                },
                "sub" to PyValue.PyBuiltin("re.sub") { args, _, file, line ->
                    if (args.size < 3) throw PyRuntimeException("TypeError", file, line, "re.sub expects pattern, repl, string")
                    val pattern = (args[0] as PyValue.PyStr).value
                    val repl = (args[1] as PyValue.PyStr).value
                    val text = (args[2] as PyValue.PyStr).value
                    PyValue.PyStr(Regex(pattern).replace(text, repl))
                },
                "split" to PyValue.PyBuiltin("re.split") { args, _, file, line ->
                    if (args.size < 2) throw PyRuntimeException("TypeError", file, line, "re.split expects pattern and string")
                    val pattern = (args[0] as PyValue.PyStr).value
                    val text = (args[1] as PyValue.PyStr).value
                    PyValue.PyList(Regex(pattern).split(text).map { PyValue.PyStr(it) }.toMutableList())
                },
                "search" to PyValue.PyBuiltin("re.search") { args, _, file, line ->
                    if (args.size < 2) throw PyRuntimeException("TypeError", file, line, "re.search expects pattern and string")
                    val pattern = (args[0] as PyValue.PyStr).value
                    val text = (args[1] as PyValue.PyStr).value
                    val m = Regex(pattern).find(text)
                    if (m == null) PyValue.PyNone else PyValue.PyStr(m.value)
                }
            )
        )

        val mathModule = PyValue.PyModuleVal(
            "math",
            linkedMapOf(
                "sqrt" to PyValue.PyBuiltin("math.sqrt") { args, _, file, line ->
                    PyValue.PyFloat(sqrt(toDouble(args[0], file, line)))
                },
                "floor" to PyValue.PyBuiltin("math.floor") { args, _, file, line ->
                    PyValue.PyInt(floor(toDouble(args[0], file, line)).toLong())
                },
                "ceil" to PyValue.PyBuiltin("math.ceil") { args, _, file, line ->
                    PyValue.PyInt(ceil(toDouble(args[0], file, line)).toLong())
                },
                "fabs" to PyValue.PyBuiltin("math.fabs") { args, _, file, line ->
                    PyValue.PyFloat(abs(toDouble(args[0], file, line)))
                },
                "pow" to PyValue.PyBuiltin("math.pow") { args, _, file, line ->
                    PyValue.PyFloat(toDouble(args[0], file, line).pow(toDouble(args[1], file, line)))
                }
            )
        )

        val stringModule = PyValue.PyModuleVal(
            "string",
            linkedMapOf(
                "punctuation" to PyValue.PyStr("!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"),
                "whitespace" to PyValue.PyStr(" \t\n\r"),
                "ascii_lowercase" to PyValue.PyStr("abcdefghijklmnopqrstuvwxyz")
            )
        )

        return mapOf(
            "re" to reModule,
            "math" to mathModule,
            "string" to stringModule
        )
    }

    fun buildBuiltins(stdout: StringBuilder, callFn: (PyValue, List<PyValue>, Map<String, PyValue>, String, Int) -> PyValue): Map<String, PyValue> {
        return mapOf(
            "print" to PyValue.PyBuiltin("print") { args, kwargs, _, _ ->
                val sep = (kwargs["sep"] as? PyValue.PyStr)?.value ?: " "
                val end = (kwargs["end"] as? PyValue.PyStr)?.value ?: "\n"
                stdout.append(args.joinToString(sep) { it.display() }).append(end)
                PyValue.PyNone
            },
            "len" to PyValue.PyBuiltin("len") { args, _, file, line ->
                val v = args.firstOrNull() ?: throw PyRuntimeException("TypeError", file, line, "len() takes 1 argument")
                val size = when (v) {
                    is PyValue.PyStr -> v.value.length
                    is PyValue.PyList -> v.items.size
                    is PyValue.PyTuple -> v.items.size
                    is PyValue.PyDict -> v.entries.size
                    is PyValue.PySet -> v.items.size
                    else -> throw PyRuntimeException("TypeError", file, line, "object of type '${v.repr()}' has no len()")
                }
                PyValue.PyInt(size.toLong())
            },
            "str" to PyValue.PyBuiltin("str") { args, _, _, _ ->
                PyValue.PyStr(args.firstOrNull()?.display() ?: "")
            },
            "int" to PyValue.PyBuiltin("int") { args, _, file, line ->
                val v = args.firstOrNull() ?: return@PyBuiltin PyValue.PyInt(0)
                when (v) {
                    is PyValue.PyInt -> v
                    is PyValue.PyFloat -> PyValue.PyInt(v.value.toLong())
                    is PyValue.PyBool -> PyValue.PyInt(if (v.value) 1L else 0L)
                    is PyValue.PyStr -> v.value.trim().toLongOrNull()?.let { PyValue.PyInt(it) }
                        ?: throw PyRuntimeException("ValueError", file, line, "invalid literal for int(): '${v.value}'")
                    else -> throw PyRuntimeException("TypeError", file, line, "cannot convert ${v.repr()} to int")
                }
            },
            "float" to PyValue.PyBuiltin("float") { args, _, file, line ->
                val v = args.firstOrNull() ?: return@PyBuiltin PyValue.PyFloat(0.0)
                when (v) {
                    is PyValue.PyFloat -> v
                    is PyValue.PyInt -> PyValue.PyFloat(v.value.toDouble())
                    is PyValue.PyStr -> v.value.trim().toDoubleOrNull()?.let { PyValue.PyFloat(it) }
                        ?: throw PyRuntimeException("ValueError", file, line, "could not convert string to float: '${v.value}'")
                    else -> throw PyRuntimeException("TypeError", file, line, "cannot convert ${v.repr()} to float")
                }
            },
            "bool" to PyValue.PyBuiltin("bool") { args, _, _, _ ->
                PyValue.PyBool(args.firstOrNull()?.isTruthy() ?: false)
            },
            "list" to PyValue.PyBuiltin("list") { args, _, file, line ->
                if (args.isEmpty()) PyValue.PyList(mutableListOf())
                else PyValue.PyList(toIterable(args[0], file, line).toMutableList())
            },
            "tuple" to PyValue.PyBuiltin("tuple") { args, _, file, line ->
                if (args.isEmpty()) PyValue.PyTuple(emptyList())
                else PyValue.PyTuple(toIterable(args[0], file, line))
            },
            "set" to PyValue.PyBuiltin("set") { args, _, file, line ->
                if (args.isEmpty()) PyValue.PySet(linkedSetOf())
                else PyValue.PySet(LinkedHashSet(toIterable(args[0], file, line)))
            },
            "dict" to PyValue.PyBuiltin("dict") { args, kwargs, _, _ ->
                val map = LinkedHashMap<PyValue, PyValue>()
                if (args.isNotEmpty() && args[0] is PyValue.PyDict) {
                    map.putAll((args[0] as PyValue.PyDict).entries)
                }
                kwargs.forEach { (k, v) -> map[PyValue.PyStr(k)] = v }
                PyValue.PyDict(map)
            },
            "range" to PyValue.PyBuiltin("range") { args, _, file, line ->
                val (start, stop, step) = when (args.size) {
                    1 -> Triple(0L, (args[0] as PyValue.PyInt).value, 1L)
                    2 -> Triple((args[0] as PyValue.PyInt).value, (args[1] as PyValue.PyInt).value, 1L)
                    3 -> Triple((args[0] as PyValue.PyInt).value, (args[1] as PyValue.PyInt).value, (args[2] as PyValue.PyInt).value)
                    else -> throw PyRuntimeException("TypeError", file, line, "range expects 1 to 3 arguments")
                }
                if (step == 0L) throw PyRuntimeException("ValueError", file, line, "range() arg 3 must not be zero")
                val out = mutableListOf<PyValue>()
                var cur = start
                while ((step > 0 && cur < stop) || (step < 0 && cur > stop)) {
                    out.add(PyValue.PyInt(cur))
                    cur += step
                    if (out.size > 10000) throw PyRuntimeException("MemoryError", file, line, "range exceeded sandbox limit")
                }
                PyValue.PyList(out)
            },
            "abs" to PyValue.PyBuiltin("abs") { args, _, file, line ->
                when (val v = args[0]) {
                    is PyValue.PyInt -> PyValue.PyInt(abs(v.value))
                    is PyValue.PyFloat -> PyValue.PyFloat(abs(v.value))
                    else -> throw PyRuntimeException("TypeError", file, line, "bad operand type for abs()")
                }
            },
            "round" to PyValue.PyBuiltin("round") { args, _, file, line ->
                val d = toDouble(args[0], file, line)
                if (args.size >= 2) {
                    val ndigits = (args[1] as PyValue.PyInt).value.toInt()
                    val factor = 10.0.pow(ndigits)
                    PyValue.PyFloat((d * factor).roundToLong() / factor)
                } else {
                    PyValue.PyInt(d.roundToLong())
                }
            },
            "sum" to PyValue.PyBuiltin("sum") { args, _, file, line ->
                val items = toIterable(args[0], file, line)
                var isFloat = false
                var acc = 0.0
                for (item in items) {
                    if (item is PyValue.PyFloat) isFloat = true
                    acc += toDouble(item, file, line)
                }
                if (isFloat) PyValue.PyFloat(acc) else PyValue.PyInt(acc.toLong())
            },
            "min" to PyValue.PyBuiltin("min") { args, _, file, line ->
                val items = if (args.size == 1) toIterable(args[0], file, line) else args
                if (items.isEmpty()) throw PyRuntimeException("ValueError", file, line, "min() arg is an empty sequence")
                items.reduce { a, b -> if (compare(a, b, file, line) <= 0) a else b }
            },
            "max" to PyValue.PyBuiltin("max") { args, _, file, line ->
                val items = if (args.size == 1) toIterable(args[0], file, line) else args
                if (items.isEmpty()) throw PyRuntimeException("ValueError", file, line, "max() arg is an empty sequence")
                items.reduce { a, b -> if (compare(a, b, file, line) >= 0) a else b }
            },
            "sorted" to PyValue.PyBuiltin("sorted") { args, kwargs, file, line ->
                val items = toIterable(args[0], file, line).toMutableList()
                val keyFn = kwargs["key"]
                val reverse = kwargs["reverse"]?.isTruthy() == true
                items.sortWith { a, b ->
                    val ka = if (keyFn != null) callFn(keyFn, listOf(a), emptyMap(), file, line) else a
                    val kb = if (keyFn != null) callFn(keyFn, listOf(b), emptyMap(), file, line) else b
                    val cmp = compare(ka, kb, file, line)
                    if (reverse) -cmp else cmp
                }
                PyValue.PyList(items)
            },
            "enumerate" to PyValue.PyBuiltin("enumerate") { args, _, file, line ->
                val start = if (args.size >= 2) (args[1] as PyValue.PyInt).value else 0L
                val items = toIterable(args[0], file, line)
                PyValue.PyList(items.mapIndexed { idx, v -> PyValue.PyTuple(listOf(PyValue.PyInt(start + idx), v)) }.toMutableList())
            },
            "any" to PyValue.PyBuiltin("any") { args, _, file, line ->
                PyValue.PyBool(toIterable(args[0], file, line).any { it.isTruthy() })
            },
            "all" to PyValue.PyBuiltin("all") { args, _, file, line ->
                PyValue.PyBool(toIterable(args[0], file, line).all { it.isTruthy() })
            },
            "ValueError" to PyValue.PyBuiltin("ValueError") { args, _, _, _ ->
                PyValue.PyStr("ValueError: ${args.firstOrNull()?.display() ?: ""}")
            },
            "ZeroDivisionError" to PyValue.PyBuiltin("ZeroDivisionError") { args, _, _, _ ->
                PyValue.PyStr("ZeroDivisionError: ${args.firstOrNull()?.display() ?: ""}")
            },
            "TypeError" to PyValue.PyBuiltin("TypeError") { args, _, _, _ ->
                PyValue.PyStr("TypeError: ${args.firstOrNull()?.display() ?: ""}")
            }
        )
    }
}
