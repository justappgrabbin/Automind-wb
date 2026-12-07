package com.example.runtime

class PyParser(
    private val tokens: List<Token>,
    private val fileName: String = "<module>"
) {
    private var pos = 0

    fun parseModule(): PyModule {
        val stmts = mutableListOf<PyStmt>()
        skipNewlines()
        while (!isAtEnd()) {
            stmts.add(parseStatement())
            skipNewlines()
        }
        return PyModule(fileName, stmts)
    }

    private fun parseStatement(): PyStmt {
        return when (peek().type) {
            TokenType.DEF -> parseFunctionDef()
            TokenType.CLASS -> parseClassDef()
            TokenType.IMPORT -> parseImport()
            TokenType.FROM -> parseFromImport()
            TokenType.IF -> parseIf()
            TokenType.FOR -> parseFor()
            TokenType.WHILE -> parseWhile()
            TokenType.TRY -> parseTry()
            else -> parseSimpleStatement()
        }
    }

    private fun parseSimpleStatement(): PyStmt {
        val tok = peek()
        val stmt = when (tok.type) {
            TokenType.RETURN -> {
                advance()
                val value = if (check(TokenType.NEWLINE) || check(TokenType.EOF) || check(TokenType.DEDENT)) {
                    null
                } else {
                    parseTupleOrExpr()
                }
                PyStmt.ReturnStmt(value, tok.line)
            }
            TokenType.RAISE -> {
                advance()
                val value = if (check(TokenType.NEWLINE) || check(TokenType.EOF)) null else parseExpr()
                PyStmt.RaiseStmt(value, tok.line)
            }
            TokenType.ASSERT -> {
                advance()
                val cond = parseExpr()
                val msg = if (match(TokenType.COMMA)) parseExpr() else null
                PyStmt.AssertStmt(cond, msg, tok.line)
            }
            TokenType.PASS -> { advance(); PyStmt.PassStmt(tok.line) }
            TokenType.BREAK -> { advance(); PyStmt.BreakStmt(tok.line) }
            TokenType.CONTINUE -> { advance(); PyStmt.ContinueStmt(tok.line) }
            else -> parseExprOrAssign()
        }
        consumeEndOfLine()
        return stmt
    }

    private fun parseExprOrAssign(): PyStmt {
        val line = peek().line
        val first = parseExpr()
        // Check for tuple unpacking: a, b = expr
        if (check(TokenType.COMMA) && first is PyExpr.NameExpr) {
            val saved = pos
            val names = mutableListOf(first.name)
            var allNames = true
            while (match(TokenType.COMMA)) {
                if (check(TokenType.ASSIGN)) break
                if (check(TokenType.IDENT)) {
                    names.add(advance().lexeme)
                } else {
                    allNames = false
                    break
                }
            }
            if (allNames && match(TokenType.ASSIGN)) {
                val rhs = parseTupleOrExpr()
                return PyStmt.MultiAssignStmt(names, rhs, line)
            }
            pos = saved
        }
        return when {
            match(TokenType.ASSIGN) -> {
                val rhs = parseTupleOrExpr()
                PyStmt.AssignStmt(first, rhs, line)
            }
            match(TokenType.PLUS_ASSIGN) -> PyStmt.AugAssignStmt(first, "+", parseExpr(), line)
            match(TokenType.MINUS_ASSIGN) -> PyStmt.AugAssignStmt(first, "-", parseExpr(), line)
            match(TokenType.STAR_ASSIGN) -> PyStmt.AugAssignStmt(first, "*", parseExpr(), line)
            match(TokenType.SLASH_ASSIGN) -> PyStmt.AugAssignStmt(first, "/", parseExpr(), line)
            else -> PyStmt.ExprStmt(first, line)
        }
    }

    private fun parseFunctionDef(): PyStmt.FunctionDef {
        val line = consume(TokenType.DEF, "Expected 'def'").line
        val name = consume(TokenType.IDENT, "Expected function name").lexeme
        consume(TokenType.LPAREN, "Expected '(' after function name")
        val params = mutableListOf<ParamDef>()
        if (!check(TokenType.RPAREN)) {
            do {
                if (check(TokenType.RPAREN)) break
                val pName = consume(TokenType.IDENT, "Expected parameter name").lexeme
                // Optional type annotation: param: str
                if (match(TokenType.COLON)) {
                    parseTypeAnnotation()
                }
                val defaultExpr = if (match(TokenType.ASSIGN)) parseExpr() else null
                params.add(ParamDef(pName, defaultExpr))
            } while (match(TokenType.COMMA))
        }
        consume(TokenType.RPAREN, "Expected ')' after parameters")
        if (match(TokenType.ARROW)) {
            parseTypeAnnotation()
        }
        consume(TokenType.COLON, "Expected ':' after function header")
        val body = parseSuite()
        return PyStmt.FunctionDef(name, params, body, line)
    }

    private fun parseTypeAnnotation() {
        // Consume simple or generic type annotations like str, int, dict[str, int], list[str]
        if (check(TokenType.IDENT) || check(TokenType.NONE)) {
            advance()
            while (match(TokenType.DOT)) {
                if (check(TokenType.IDENT)) advance()
            }
            if (match(TokenType.LBRACKET)) {
                var depth = 1
                while (!isAtEnd() && depth > 0) {
                    when (advance().type) {
                        TokenType.LBRACKET -> depth++
                        TokenType.RBRACKET -> depth--
                        else -> {}
                    }
                }
            }
        }
    }

    private fun parseClassDef(): PyStmt.ClassDef {
        val line = consume(TokenType.CLASS, "Expected 'class'").line
        val name = consume(TokenType.IDENT, "Expected class name").lexeme
        if (match(TokenType.LPAREN)) {
            while (!isAtEnd() && !check(TokenType.RPAREN)) advance()
            consume(TokenType.RPAREN, "Expected ')'")
        }
        consume(TokenType.COLON, "Expected ':' after class header")
        val body = parseSuite()
        return PyStmt.ClassDef(name, body, line)
    }

    private fun parseImport(): PyStmt.ImportStmt {
        val line = consume(TokenType.IMPORT, "Expected 'import'").line
        val name = parseDottedName()
        val alias = if (match(TokenType.AS)) consume(TokenType.IDENT, "Expected alias").lexeme else null
        consumeEndOfLine()
        return PyStmt.ImportStmt(name, alias, line)
    }

    private fun parseFromImport(): PyStmt.FromImportStmt {
        val line = consume(TokenType.FROM, "Expected 'from'").line
        val moduleName = parseDottedName()
        consume(TokenType.IMPORT, "Expected 'import'")
        val names = mutableListOf<Pair<String, String?>>()
        val parens = match(TokenType.LPAREN)
        do {
            if (parens && check(TokenType.RPAREN)) break
            val item = if (match(TokenType.STAR)) "*" else consume(TokenType.IDENT, "Expected imported name").lexeme
            val alias = if (match(TokenType.AS)) consume(TokenType.IDENT, "Expected alias").lexeme else null
            names.add(item to alias)
        } while (match(TokenType.COMMA))
        if (parens) consume(TokenType.RPAREN, "Expected ')'")
        consumeEndOfLine()
        return PyStmt.FromImportStmt(moduleName, names, line)
    }

    private fun parseDottedName(): String {
        val sb = StringBuilder(consume(TokenType.IDENT, "Expected module name").lexeme)
        while (match(TokenType.DOT)) {
            sb.append('.').append(consume(TokenType.IDENT, "Expected submodule name").lexeme)
        }
        return sb.toString()
    }

    private fun parseIf(): PyStmt.IfStmt {
        val line = consume(TokenType.IF, "Expected 'if'").line
        val branches = mutableListOf<Pair<PyExpr, List<PyStmt>>>()
        val cond = parseExpr()
        consume(TokenType.COLON, "Expected ':' after if condition")
        branches.add(cond to parseSuite())
        while (match(TokenType.ELIF)) {
            val elifCond = parseExpr()
            consume(TokenType.COLON, "Expected ':' after elif condition")
            branches.add(elifCond to parseSuite())
        }
        val elseBody = if (match(TokenType.ELSE)) {
            consume(TokenType.COLON, "Expected ':' after else")
            parseSuite()
        } else emptyList()
        return PyStmt.IfStmt(branches, elseBody, line)
    }

    private fun parseFor(): PyStmt.ForStmt {
        val line = consume(TokenType.FOR, "Expected 'for'").line
        val targets = mutableListOf<String>()
        targets.add(consume(TokenType.IDENT, "Expected loop variable").lexeme)
        while (match(TokenType.COMMA)) {
            targets.add(consume(TokenType.IDENT, "Expected loop variable").lexeme)
        }
        consume(TokenType.IN, "Expected 'in' in for loop")
        val iterable = parseExpr()
        consume(TokenType.COLON, "Expected ':' after for header")
        val body = parseSuite()
        return PyStmt.ForStmt(targets, iterable, body, line)
    }

    private fun parseWhile(): PyStmt.WhileStmt {
        val line = consume(TokenType.WHILE, "Expected 'while'").line
        val cond = parseExpr()
        consume(TokenType.COLON, "Expected ':' after while condition")
        val body = parseSuite()
        return PyStmt.WhileStmt(cond, body, line)
    }

    private fun parseTry(): PyStmt.TryStmt {
        val line = consume(TokenType.TRY, "Expected 'try'").line
        consume(TokenType.COLON, "Expected ':' after try")
        val tryBody = parseSuite()
        consume(TokenType.EXCEPT, "Expected 'except' block")
        var exceptType: String? = null
        var exceptVar: String? = null
        if (!check(TokenType.COLON)) {
            exceptType = consume(TokenType.IDENT, "Expected exception type").lexeme
            if (match(TokenType.AS)) {
                exceptVar = consume(TokenType.IDENT, "Expected exception variable").lexeme
            }
        }
        consume(TokenType.COLON, "Expected ':' after except")
        val exceptBody = parseSuite()
        return PyStmt.TryStmt(tryBody, exceptType, exceptVar, exceptBody, line)
    }

    private fun parseSuite(): List<PyStmt> {
        if (!check(TokenType.NEWLINE)) {
            return listOf(parseSimpleStatement())
        }
        skipNewlines()
        consume(TokenType.INDENT, "Expected an indented block")
        val stmts = mutableListOf<PyStmt>()
        skipNewlines()
        while (!check(TokenType.DEDENT) && !isAtEnd()) {
            stmts.add(parseStatement())
            skipNewlines()
        }
        consume(TokenType.DEDENT, "Expected dedent")
        return stmts
    }

    private fun parseTupleOrExpr(): PyExpr {
        val line = peek().line
        val first = parseExpr()
        if (!check(TokenType.COMMA)) return first
        val elems = mutableListOf(first)
        while (match(TokenType.COMMA)) {
            if (check(TokenType.NEWLINE) || check(TokenType.EOF) || check(TokenType.RPAREN)) break
            elems.add(parseExpr())
        }
        return PyExpr.TupleExpr(elems, line)
    }

    fun parseExpr(): PyExpr {
        if (check(TokenType.LAMBDA)) return parseLambda()
        val expr = parseOr()
        if (match(TokenType.IF)) {
            val cond = parseOr()
            consume(TokenType.ELSE, "Expected 'else' in conditional expression")
            val elseExpr = parseExpr()
            return PyExpr.TernaryExpr(expr, cond, elseExpr, expr.line)
        }
        return expr
    }

    private fun parseLambda(): PyExpr {
        val line = consume(TokenType.LAMBDA, "Expected 'lambda'").line
        val params = mutableListOf<String>()
        if (!check(TokenType.COLON)) {
            do {
                params.add(consume(TokenType.IDENT, "Expected lambda parameter").lexeme)
            } while (match(TokenType.COMMA))
        }
        consume(TokenType.COLON, "Expected ':' in lambda")
        val body = parseExpr()
        return PyExpr.LambdaExpr(params, body, line)
    }

    private fun parseOr(): PyExpr {
        var left = parseAnd()
        while (match(TokenType.OR)) {
            val right = parseAnd()
            left = PyExpr.BoolOpExpr("or", left, right, left.line)
        }
        return left
    }

    private fun parseAnd(): PyExpr {
        var left = parseNot()
        while (match(TokenType.AND)) {
            val right = parseNot()
            left = PyExpr.BoolOpExpr("and", left, right, left.line)
        }
        return left
    }

    private fun parseNot(): PyExpr {
        if (check(TokenType.NOT)) {
            val tok = advance()
            return PyExpr.UnaryExpr("not", parseNot(), tok.line)
        }
        return parseComparison()
    }

    private fun parseComparison(): PyExpr {
        val left = parseAddSub()
        val ops = mutableListOf<String>()
        val comps = mutableListOf<PyExpr>()
        while (true) {
            val op = when (peek().type) {
                TokenType.EQ -> { advance(); "==" }
                TokenType.NEQ -> { advance(); "!=" }
                TokenType.LT -> { advance(); "<" }
                TokenType.LTE -> { advance(); "<=" }
                TokenType.GT -> { advance(); ">" }
                TokenType.GTE -> { advance(); ">=" }
                TokenType.IN -> { advance(); "in" }
                TokenType.NOT -> {
                    if (peekNext().type == TokenType.IN) {
                        advance(); advance(); "not in"
                    } else null
                }
                TokenType.IS -> {
                    advance()
                    if (match(TokenType.NOT)) "is not" else "is"
                }
                else -> null
            } ?: break
            ops.add(op)
            comps.add(parseAddSub())
        }
        return if (ops.isEmpty()) left else PyExpr.CompareExpr(left, ops, comps, left.line)
    }

    private fun parseAddSub(): PyExpr {
        var left = parseMulDiv()
        while (check(TokenType.PLUS) || check(TokenType.MINUS)) {
            val op = advance().lexeme
            left = PyExpr.BinaryExpr(left, op, parseMulDiv(), left.line)
        }
        return left
    }

    private fun parseMulDiv(): PyExpr {
        var left = parseUnary()
        while (check(TokenType.STAR) || check(TokenType.SLASH) || check(TokenType.DOUBLE_SLASH) || check(TokenType.PERCENT)) {
            val op = advance().lexeme
            left = PyExpr.BinaryExpr(left, op, parseUnary(), left.line)
        }
        return left
    }

    private fun parseUnary(): PyExpr {
        if (check(TokenType.MINUS) || check(TokenType.PLUS)) {
            val tok = advance()
            return PyExpr.UnaryExpr(tok.lexeme, parseUnary(), tok.line)
        }
        return parsePower()
    }

    private fun parsePower(): PyExpr {
        val base = parsePostfix()
        if (match(TokenType.DOUBLE_STAR)) {
            return PyExpr.BinaryExpr(base, "**", parseUnary(), base.line)
        }
        return base
    }

    private fun parsePostfix(): PyExpr {
        var expr = parsePrimary()
        while (true) {
            when {
                match(TokenType.LPAREN) -> {
                    val args = mutableListOf<KeywordArg>()
                    if (!check(TokenType.RPAREN)) {
                        do {
                            if (check(TokenType.RPAREN)) break
                            if (check(TokenType.IDENT) && peekNext().type == TokenType.ASSIGN) {
                                val kwName = advance().lexeme
                                advance()
                                args.add(KeywordArg(kwName, parseExpr()))
                            } else {
                                args.add(KeywordArg(null, parseExpr()))
                            }
                        } while (match(TokenType.COMMA))
                    }
                    consume(TokenType.RPAREN, "Expected ')' after arguments")
                    expr = PyExpr.CallExpr(expr, args, expr.line)
                }
                match(TokenType.DOT) -> {
                    val attr = consume(TokenType.IDENT, "Expected attribute name").lexeme
                    expr = PyExpr.AttrExpr(expr, attr, expr.line)
                }
                match(TokenType.LBRACKET) -> {
                    expr = parseSubscriptOrSlice(expr)
                }
                else -> break
            }
        }
        return expr
    }

    private fun parseSubscriptOrSlice(target: PyExpr): PyExpr {
        var start: PyExpr? = null
        var isSlice = false
        if (!check(TokenType.COLON)) {
            start = parseExpr()
        }
        if (match(TokenType.COLON)) {
            isSlice = true
            val stop = if (!check(TokenType.COLON) && !check(TokenType.RBRACKET)) parseExpr() else null
            val step = if (match(TokenType.COLON)) {
                if (!check(TokenType.RBRACKET)) parseExpr() else null
            } else null
            consume(TokenType.RBRACKET, "Expected ']'")
            return PyExpr.SliceExpr(target, start, stop, step, target.line)
        }
        consume(TokenType.RBRACKET, "Expected ']'")
        return PyExpr.SubscriptExpr(
            target,
            start ?: throw PySyntaxException(fileName, target.line, 1, "Empty subscript"),
            target.line
        )
    }

    private fun parsePrimary(): PyExpr {
        val tok = peek()
        return when (tok.type) {
            TokenType.INT -> { advance(); PyExpr.IntLit(tok.lexeme.toLong(), tok.line) }
            TokenType.FLOAT -> { advance(); PyExpr.FloatLit(tok.lexeme.toDouble(), tok.line) }
            TokenType.STRING -> { advance(); PyExpr.StrLit(tok.lexeme, tok.line) }
            TokenType.FSTRING -> { advance(); PyExpr.FStrLit(tok.lexeme, tok.line) }
            TokenType.TRUE -> { advance(); PyExpr.BoolLit(true, tok.line) }
            TokenType.FALSE -> { advance(); PyExpr.BoolLit(false, tok.line) }
            TokenType.NONE -> { advance(); PyExpr.NoneLit(tok.line) }
            TokenType.IDENT -> { advance(); PyExpr.NameExpr(tok.lexeme, tok.line) }
            TokenType.LPAREN -> {
                advance()
                if (match(TokenType.RPAREN)) return PyExpr.TupleExpr(emptyList(), tok.line)
                val first = parseExpr()
                if (match(TokenType.COMMA)) {
                    val elems = mutableListOf(first)
                    while (!check(TokenType.RPAREN) && !isAtEnd()) {
                        elems.add(parseExpr())
                        if (!match(TokenType.COMMA)) break
                    }
                    consume(TokenType.RPAREN, "Expected ')'")
                    PyExpr.TupleExpr(elems, tok.line)
                } else {
                    consume(TokenType.RPAREN, "Expected ')'")
                    first
                }
            }
            TokenType.LBRACKET -> {
                advance()
                if (match(TokenType.RBRACKET)) return PyExpr.ListExpr(emptyList(), tok.line)
                val first = parseExpr()
                if (match(TokenType.FOR)) {
                    val targets = mutableListOf(consume(TokenType.IDENT, "Expected target").lexeme)
                    while (match(TokenType.COMMA)) {
                        targets.add(consume(TokenType.IDENT, "Expected target").lexeme)
                    }
                    consume(TokenType.IN, "Expected 'in'")
                    val iterable = parseOr()
                    val cond = if (match(TokenType.IF)) parseExpr() else null
                    consume(TokenType.RBRACKET, "Expected ']'")
                    PyExpr.ListCompExpr(first, targets, iterable, cond, tok.line)
                } else {
                    val elems = mutableListOf(first)
                    while (match(TokenType.COMMA)) {
                        if (check(TokenType.RBRACKET)) break
                        elems.add(parseExpr())
                    }
                    consume(TokenType.RBRACKET, "Expected ']'")
                    PyExpr.ListExpr(elems, tok.line)
                }
            }
            TokenType.LBRACE -> {
                advance()
                if (match(TokenType.RBRACE)) return PyExpr.DictExpr(emptyList(), tok.line)
                val first = parseExpr()
                if (match(TokenType.COLON)) {
                    val entries = mutableListOf(first to parseExpr())
                    while (match(TokenType.COMMA)) {
                        if (check(TokenType.RBRACE)) break
                        val k = parseExpr()
                        consume(TokenType.COLON, "Expected ':' in dict literal")
                        entries.add(k to parseExpr())
                    }
                    consume(TokenType.RBRACE, "Expected '}'")
                    PyExpr.DictExpr(entries, tok.line)
                } else {
                    val elems = mutableListOf(first)
                    while (match(TokenType.COMMA)) {
                        if (check(TokenType.RBRACE)) break
                        elems.add(parseExpr())
                    }
                    consume(TokenType.RBRACE, "Expected '}'")
                    PyExpr.SetExpr(elems, tok.line)
                }
            }
            else -> throw PySyntaxException(
                fileName,
                tok.line,
                tok.column,
                "Unexpected token '${tok.lexeme}' (${tok.type})"
            )
        }
    }

    private fun skipNewlines() {
        while (check(TokenType.NEWLINE)) advance()
    }

    private fun consumeEndOfLine() {
        if (check(TokenType.NEWLINE)) advance()
        else if (!check(TokenType.EOF) && !check(TokenType.DEDENT)) {
            val tok = peek()
            throw PySyntaxException(fileName, tok.line, tok.column, "Expected end of line, found '${tok.lexeme}'")
        }
    }

    private fun check(type: TokenType): Boolean = peek().type == type
    private fun match(type: TokenType): Boolean {
        if (check(type)) {
            advance()
            return true
        }
        return false
    }

    private fun consume(type: TokenType, msg: String): Token {
        if (check(type)) return advance()
        val tok = peek()
        throw PySyntaxException(fileName, tok.line, tok.column, "$msg, got '${tok.lexeme}'")
    }

    private fun peek(): Token = tokens[pos.coerceAtMost(tokens.lastIndex)]
    private fun peekNext(): Token = tokens[(pos + 1).coerceAtMost(tokens.lastIndex)]
    private fun advance(): Token = tokens[pos++].also { if (pos > tokens.size) pos = tokens.size }
    private fun isAtEnd(): Boolean = peek().type == TokenType.EOF
}
