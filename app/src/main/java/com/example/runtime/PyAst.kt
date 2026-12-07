package com.example.runtime

data class PyModule(
    val fileName: String,
    val statements: List<PyStmt>
)

data class ParamDef(
    val name: String,
    val defaultExpr: PyExpr? = null
)

sealed class PyStmt {
    abstract val line: Int

    data class FunctionDef(
        val name: String,
        val params: List<ParamDef>,
        val body: List<PyStmt>,
        override val line: Int
    ) : PyStmt()

    data class ClassDef(
        val name: String,
        val body: List<PyStmt>,
        override val line: Int
    ) : PyStmt()

    data class ImportStmt(
        val moduleName: String,
        val alias: String?,
        override val line: Int
    ) : PyStmt()

    data class FromImportStmt(
        val moduleName: String,
        val names: List<Pair<String, String?>>,
        override val line: Int
    ) : PyStmt()

    data class IfStmt(
        val branches: List<Pair<PyExpr, List<PyStmt>>>,
        val elseBody: List<PyStmt>,
        override val line: Int
    ) : PyStmt()

    data class ForStmt(
        val targets: List<String>,
        val iterable: PyExpr,
        val body: List<PyStmt>,
        override val line: Int
    ) : PyStmt()

    data class WhileStmt(
        val condition: PyExpr,
        val body: List<PyStmt>,
        override val line: Int
    ) : PyStmt()

    data class TryStmt(
        val tryBody: List<PyStmt>,
        val exceptType: String?,
        val exceptVar: String?,
        val exceptBody: List<PyStmt>,
        override val line: Int
    ) : PyStmt()

    data class ReturnStmt(
        val value: PyExpr?,
        override val line: Int
    ) : PyStmt()

    data class RaiseStmt(
        val expr: PyExpr?,
        override val line: Int
    ) : PyStmt()

    data class AssertStmt(
        val condition: PyExpr,
        val message: PyExpr?,
        override val line: Int
    ) : PyStmt()

    data class AssignStmt(
        val target: PyExpr,
        val value: PyExpr,
        override val line: Int
    ) : PyStmt()

    data class MultiAssignStmt(
        val targets: List<String>,
        val value: PyExpr,
        override val line: Int
    ) : PyStmt()

    data class AugAssignStmt(
        val target: PyExpr,
        val op: String,
        val value: PyExpr,
        override val line: Int
    ) : PyStmt()

    data class ExprStmt(
        val expr: PyExpr,
        override val line: Int
    ) : PyStmt()

    data class PassStmt(override val line: Int) : PyStmt()
    data class BreakStmt(override val line: Int) : PyStmt()
    data class ContinueStmt(override val line: Int) : PyStmt()
}

data class KeywordArg(val name: String?, val value: PyExpr)

sealed class PyExpr {
    abstract val line: Int

    data class IntLit(val value: Long, override val line: Int) : PyExpr()
    data class FloatLit(val value: Double, override val line: Int) : PyExpr()
    data class StrLit(val value: String, override val line: Int) : PyExpr()
    data class FStrLit(val template: String, override val line: Int) : PyExpr()
    data class BoolLit(val value: Boolean, override val line: Int) : PyExpr()
    data class NoneLit(override val line: Int) : PyExpr()
    data class NameExpr(val name: String, override val line: Int) : PyExpr()
    data class ListExpr(val elements: List<PyExpr>, override val line: Int) : PyExpr()
    data class TupleExpr(val elements: List<PyExpr>, override val line: Int) : PyExpr()
    data class DictExpr(val entries: List<Pair<PyExpr, PyExpr>>, override val line: Int) : PyExpr()
    data class SetExpr(val elements: List<PyExpr>, override val line: Int) : PyExpr()

    data class ListCompExpr(
        val elementExpr: PyExpr,
        val targets: List<String>,
        val iterable: PyExpr,
        val condition: PyExpr?,
        override val line: Int
    ) : PyExpr()

    data class UnaryExpr(val op: String, val operand: PyExpr, override val line: Int) : PyExpr()
    data class BinaryExpr(val left: PyExpr, val op: String, val right: PyExpr, override val line: Int) : PyExpr()
    data class BoolOpExpr(val op: String, val left: PyExpr, val right: PyExpr, override val line: Int) : PyExpr()
    data class CompareExpr(
        val left: PyExpr,
        val ops: List<String>,
        val comparators: List<PyExpr>,
        override val line: Int
    ) : PyExpr()

    data class CallExpr(
        val callee: PyExpr,
        val args: List<KeywordArg>,
        override val line: Int
    ) : PyExpr()

    data class AttrExpr(val obj: PyExpr, val attr: String, override val line: Int) : PyExpr()
    data class SubscriptExpr(val obj: PyExpr, val index: PyExpr, override val line: Int) : PyExpr()
    data class SliceExpr(
        val obj: PyExpr,
        val start: PyExpr?,
        val stop: PyExpr?,
        val step: PyExpr?,
        override val line: Int
    ) : PyExpr()

    data class TernaryExpr(
        val thenExpr: PyExpr,
        val condition: PyExpr,
        val elseExpr: PyExpr,
        override val line: Int
    ) : PyExpr()

    data class LambdaExpr(
        val params: List<String>,
        val body: PyExpr,
        override val line: Int
    ) : PyExpr()
}
