package com.example.runtime

enum class TokenType {
    INDENT, DEDENT, NEWLINE, EOF,
    IDENT, INT, FLOAT, STRING, FSTRING,
    // Keywords
    DEF, RETURN, IF, ELIF, ELSE, FOR, WHILE, IN, NOT, AND, OR,
    TRUE, FALSE, NONE, IMPORT, FROM, AS, TRY, EXCEPT, RAISE, ASSERT,
    PASS, BREAK, CONTINUE, CLASS, LAMBDA, IS,
    // Operators & Delimiters
    PLUS, MINUS, STAR, SLASH, DOUBLE_SLASH, PERCENT, DOUBLE_STAR,
    EQ, NEQ, LT, LTE, GT, GTE,
    ASSIGN, PLUS_ASSIGN, MINUS_ASSIGN, STAR_ASSIGN, SLASH_ASSIGN,
    LPAREN, RPAREN, LBRACKET, RBRACKET, LBRACE, RBRACE,
    COMMA, COLON, DOT, ARROW
}

data class Token(
    val type: TokenType,
    val lexeme: String,
    val line: Int,
    val column: Int
)

class PySyntaxException(
    val fileName: String,
    val line: Int,
    val column: Int,
    override val message: String
) : RuntimeException("SyntaxError in $fileName:$line:$column: $message")

open class PyRuntimeException(
    val errorType: String,
    val fileName: String,
    val line: Int,
    override val message: String,
    val expected: String? = null,
    val actual: String? = null,
    val callStack: List<String> = emptyList()
) : RuntimeException("$errorType at $fileName:$line: $message")

class PyLexer(private val source: String, private val fileName: String = "<module>") {
    private val keywords = mapOf(
        "def" to TokenType.DEF,
        "return" to TokenType.RETURN,
        "if" to TokenType.IF,
        "elif" to TokenType.ELIF,
        "else" to TokenType.ELSE,
        "for" to TokenType.FOR,
        "while" to TokenType.WHILE,
        "in" to TokenType.IN,
        "not" to TokenType.NOT,
        "and" to TokenType.AND,
        "or" to TokenType.OR,
        "True" to TokenType.TRUE,
        "False" to TokenType.FALSE,
        "None" to TokenType.NONE,
        "import" to TokenType.IMPORT,
        "from" to TokenType.FROM,
        "as" to TokenType.AS,
        "try" to TokenType.TRY,
        "except" to TokenType.EXCEPT,
        "raise" to TokenType.RAISE,
        "assert" to TokenType.ASSERT,
        "pass" to TokenType.PASS,
        "break" to TokenType.BREAK,
        "continue" to TokenType.CONTINUE,
        "class" to TokenType.CLASS,
        "lambda" to TokenType.LAMBDA,
        "is" to TokenType.IS
    )

    fun tokenize(): List<Token> {
        val tokens = mutableListOf<Token>()
        val indentStack = ArrayDeque<Int>().apply { addLast(0) }
        val normalized = source.replace("\r\n", "\n").replace("\r", "\n")
        val lines = normalized.split("\n")
        var parenDepth = 0
        var inTripleQuote: String? = null
        var tripleStartLine = 1
        val tripleBuffer = StringBuilder()

        for ((lineIdx, rawLine) in lines.withIndex()) {
            val lineNum = lineIdx + 1
            if (inTripleQuote != null) {
                val closeIdx = rawLine.indexOf(inTripleQuote)
                if (closeIdx >= 0) {
                    tripleBuffer.append(rawLine.substring(0, closeIdx))
                    tokens.add(Token(TokenType.STRING, tripleBuffer.toString(), tripleStartLine, 1))
                    inTripleQuote = null
                    tripleBuffer.clear()
                    val rest = rawLine.substring(closeIdx + 3)
                    parenDepth = lexLineSegment(rest, lineNum, closeIdx + 4, tokens, parenDepth)
                    if (parenDepth == 0 && tokens.lastOrNull()?.type != TokenType.NEWLINE) {
                        tokens.add(Token(TokenType.NEWLINE, "\n", lineNum, rawLine.length + 1))
                    }
                } else {
                    tripleBuffer.append(rawLine).append("\n")
                }
                continue
            }

            // Skip empty or comment-only lines when outside parentheses
            val trimmed = rawLine.trimStart(' ', '\t')
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue
            }

            if (parenDepth == 0) {
                var indent = 0
                var k = 0
                while (k < rawLine.length && (rawLine[k] == ' ' || rawLine[k] == '\t')) {
                    indent += if (rawLine[k] == '\t') 4 else 1
                    k++
                }
                val currentIndent = indentStack.last()
                if (indent > currentIndent) {
                    indentStack.addLast(indent)
                    tokens.add(Token(TokenType.INDENT, "", lineNum, 1))
                } else if (indent < currentIndent) {
                    while (indentStack.size > 1 && indent < indentStack.last()) {
                        indentStack.removeLast()
                        tokens.add(Token(TokenType.DEDENT, "", lineNum, 1))
                    }
                    if (indent != indentStack.last()) {
                        throw PySyntaxException(fileName, lineNum, 1, "Unindent does not match any outer indentation level")
                    }
                }
            }

            // Check for standalone multi-line triple-quoted string starting on this line
            var i = 0
            while (i < rawLine.length && (rawLine[i] == ' ' || rawLine[i] == '\t')) i++
            if (i + 2 < rawLine.length && (rawLine.startsWith("\"\"\"", i) || rawLine.startsWith("'''", i))) {
                val delim = rawLine.substring(i, i + 3)
                val endSameLine = rawLine.indexOf(delim, i + 3)
                if (endSameLine < 0) {
                    inTripleQuote = delim
                    tripleStartLine = lineNum
                    tripleBuffer.clear()
                    tripleBuffer.append(rawLine.substring(i + 3)).append("\n")
                    continue
                }
            }

            parenDepth = lexLineSegment(rawLine, lineNum, 1, tokens, parenDepth)
            if (parenDepth == 0) {
                tokens.add(Token(TokenType.NEWLINE, "\n", lineNum, rawLine.length + 1))
            }
        }

        if (inTripleQuote != null) {
            throw PySyntaxException(fileName, tripleStartLine, 1, "Unterminated triple-quoted string")
        }
        if (parenDepth != 0) {
            throw PySyntaxException(fileName, lines.size, 1, "Unclosed bracket or parenthesis")
        }
        while (indentStack.size > 1) {
            indentStack.removeLast()
            tokens.add(Token(TokenType.DEDENT, "", lines.size + 1, 1))
        }
        tokens.add(Token(TokenType.EOF, "", lines.size + 1, 1))
        return tokens
    }

    private fun lexLineSegment(
        line: String,
        lineNum: Int,
        colOffset: Int,
        tokens: MutableList<Token>,
        initialParenDepth: Int
    ): Int {
        var i = 0
        var parenDepth = initialParenDepth
        val n = line.length

        while (i < n) {
            val c = line[i]
            val col = colOffset + i
            when {
                c == ' ' || c == '\t' -> i++
                c == '#' -> break
                // Raw or f-string prefix
                (c == 'r' || c == 'R' || c == 'f' || c == 'F') && i + 1 < n && (line[i + 1] == '"' || line[i + 1] == '\'') -> {
                    val isRaw = c == 'r' || c == 'R'
                    val isF = c == 'f' || c == 'F'
                    val (strVal, nextIdx) = readString(line, i + 1, lineNum, col, isRaw)
                    tokens.add(Token(if (isF) TokenType.FSTRING else TokenType.STRING, strVal, lineNum, col))
                    i = nextIdx
                }
                c == '"' || c == '\'' -> {
                    val (strVal, nextIdx) = readString(line, i, lineNum, col, isRaw = false)
                    tokens.add(Token(TokenType.STRING, strVal, lineNum, col))
                    i = nextIdx
                }
                c.isDigit() -> {
                    val start = i
                    var isFloat = false
                    while (i < n && line[i].isDigit()) i++
                    if (i < n && line[i] == '.' && i + 1 < n && line[i + 1].isDigit()) {
                        isFloat = true
                        i++
                        while (i < n && line[i].isDigit()) i++
                    }
                    val numStr = line.substring(start, i)
                    tokens.add(Token(if (isFloat) TokenType.FLOAT else TokenType.INT, numStr, lineNum, col))
                }
                c.isLetter() || c == '_' -> {
                    val start = i
                    while (i < n && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                    val word = line.substring(start, i)
                    val kw = keywords[word]
                    tokens.add(Token(kw ?: TokenType.IDENT, word, lineNum, col))
                }
                else -> {
                    val two = if (i + 1 < n) line.substring(i, i + 2) else ""
                    val twoType = when (two) {
                        "==" -> TokenType.EQ
                        "!=" -> TokenType.NEQ
                        "<=" -> TokenType.LTE
                        ">=" -> TokenType.GTE
                        "//" -> TokenType.DOUBLE_SLASH
                        "**" -> TokenType.DOUBLE_STAR
                        "+=" -> TokenType.PLUS_ASSIGN
                        "-=" -> TokenType.MINUS_ASSIGN
                        "*=" -> TokenType.STAR_ASSIGN
                        "/=" -> TokenType.SLASH_ASSIGN
                        "->" -> TokenType.ARROW
                        else -> null
                    }
                    if (twoType != null) {
                        tokens.add(Token(twoType, two, lineNum, col))
                        i += 2
                    } else {
                        val oneType = when (c) {
                            '+' -> TokenType.PLUS
                            '-' -> TokenType.MINUS
                            '*' -> TokenType.STAR
                            '/' -> TokenType.SLASH
                            '%' -> TokenType.PERCENT
                            '<' -> TokenType.LT
                            '>' -> TokenType.GT
                            '=' -> TokenType.ASSIGN
                            '(' -> { parenDepth++; TokenType.LPAREN }
                            ')' -> { parenDepth--; TokenType.RPAREN }
                            '[' -> { parenDepth++; TokenType.LBRACKET }
                            ']' -> { parenDepth--; TokenType.RBRACKET }
                            '{' -> { parenDepth++; TokenType.LBRACE }
                            '}' -> { parenDepth--; TokenType.RBRACE }
                            ',' -> TokenType.COMMA
                            ':' -> TokenType.COLON
                            '.' -> TokenType.DOT
                            else -> throw PySyntaxException(fileName, lineNum, col, "Unexpected character '$c'")
                        }
                        tokens.add(Token(oneType, c.toString(), lineNum, col))
                        i++
                    }
                }
            }
        }
        return parenDepth
    }

    private fun readString(
        line: String,
        startIdx: Int,
        lineNum: Int,
        col: Int,
        isRaw: Boolean
    ): Pair<String, Int> {
        val quote = line[startIdx]
        val triple = startIdx + 2 < line.length && line[startIdx + 1] == quote && line[startIdx + 2] == quote
        var i = if (triple) startIdx + 3 else startIdx + 1
        val sb = StringBuilder()
        while (i < line.length) {
            if (triple && i + 2 < line.length && line[i] == quote && line[i + 1] == quote && line[i + 2] == quote) {
                return sb.toString() to (i + 3)
            }
            if (!triple && line[i] == quote) {
                return sb.toString() to (i + 1)
            }
            if (line[i] == '\\' && !isRaw && i + 1 < line.length) {
                val esc = line[i + 1]
                sb.append(
                    when (esc) {
                        'n' -> '\n'
                        't' -> '\t'
                        'r' -> '\r'
                        '\\' -> '\\'
                        '\'' -> '\''
                        '"' -> '"'
                        else -> {
                            sb.append('\\')
                            esc
                        }
                    }
                )
                i += 2
            } else {
                sb.append(line[i])
                i++
            }
        }
        throw PySyntaxException(fileName, lineNum, col, "Unterminated string literal")
    }
}
