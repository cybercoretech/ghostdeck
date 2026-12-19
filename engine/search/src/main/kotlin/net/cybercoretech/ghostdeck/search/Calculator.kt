package net.cybercoretech.ghostdeck.search

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * A small local calculator (design §5.6): `+ - * /` (also `×` `÷`), right-associative `^` that binds tighter
 * than unary minus, parentheses, postfix `%` (÷100), `x% of y`, `sqrt abs round ln log` and `pi e`.
 */
object Calculator {
    private val FUNCTIONS: Map<String, (Double) -> Double> = mapOf(
        "sqrt" to ::sqrt, "abs" to ::abs, "ln" to ::ln, "log" to ::log10,
        // Half up, as people expect from a calculator ("round(2.5)" = 3), not banker's rounding.
        "round" to { v -> if (v < 0) -floor(-v + 0.5) else floor(v + 0.5) },
    )
    private val CONSTANTS = mapOf("pi" to Math.PI, "e" to Math.E)

    /**
     * The value of [text], or null when it isn't an expression (no operator and no function call: "42",
     * "pi", "spotify"), doesn't parse, or has no finite result (`10/0`, `sqrt(-1)`).
     */
    fun evaluate(text: String): Double? {
        val tokens = tokenize(text) ?: return null
        if (tokens.isEmpty()) return null
        val isExpression = tokens.any { it is Tok.Op || (it is Tok.Name && it.name in FUNCTIONS) }
        if (!isExpression) return null
        val parser = Parser(tokens)
        val value = try {
            parser.expr().also { if (!parser.atEnd()) throw ParseError }
        } catch (_: ParseError) {
            return null
        }
        return value.takeIf { it.isFinite() }
    }

    private object ParseError : RuntimeException() {
        private fun readResolve(): Any = ParseError
    }

    private sealed interface Tok {
        data class Num(val value: Double) : Tok
        data class Op(val op: Char) : Tok
        data class Name(val name: String) : Tok
    }

    private fun tokenize(text: String): List<Tok>? {
        val out = mutableListOf<Tok>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || (c == '.' && i + 1 < text.length && text[i + 1].isDigit()) -> {
                    val start = i
                    while (i < text.length && (text[i].isDigit() || text[i] == '.')) i++
                    out += Tok.Num(text.substring(start, i).toDoubleOrNull() ?: return null)
                }
                c.isLetter() -> {
                    val start = i
                    while (i < text.length && text[i].isLetter()) i++
                    out += Tok.Name(text.substring(start, i).lowercase())
                }
                c in "+-*/^%()" -> { out += Tok.Op(c); i++ }
                c == '×' -> { out += Tok.Op('*'); i++ }
                c == '÷' -> { out += Tok.Op('/'); i++ }
                else -> return null
            }
        }
        return out
    }

    private class Parser(private val tokens: List<Tok>) {
        private var pos = 0
        fun atEnd() = pos == tokens.size
        private fun peek(): Tok? = tokens.getOrNull(pos)
        private fun peekOp(op: Char) = (peek() as? Tok.Op)?.op == op
        private fun take(): Tok = tokens.getOrNull(pos++) ?: throw ParseError
        private fun expectOp(op: Char) { if (!peekOp(op)) throw ParseError; pos++ }

        fun expr(): Double {
            var v = term()
            while (true) {
                v = when {
                    peekOp('+') -> { pos++; v + term() }
                    peekOp('-') -> { pos++; v - term() }
                    else -> return v
                }
            }
        }

        private fun term(): Double {
            var v = unary()
            while (true) {
                v = when {
                    peekOp('*') -> { pos++; v * unary() }
                    peekOp('/') -> { pos++; v / unary() }
                    else -> return v
                }
            }
        }

        private fun unary(): Double = when {
            peekOp('-') -> { pos++; -unary() }
            peekOp('+') -> { pos++; unary() }
            else -> power()
        }

        private fun power(): Double {
            val base = postfix()
            if (peekOp('^')) { pos++; return base.pow(unary()) }
            return base
        }

        private fun postfix(): Double {
            var v = primary()
            while (peekOp('%')) {
                pos++
                val next = peek()
                v = when {
                    next is Tok.Name && next.name == "of" -> { pos++; v / 100 * unary() }
                    next == null || next is Tok.Op && next.op != '(' -> v / 100
                    else -> throw ParseError // "5 % 3": modulo is not supported
                }
            }
            return v
        }

        private fun primary(): Double = when (val t = take()) {
            is Tok.Num -> t.value
            is Tok.Op -> if (t.op == '(') expr().also { expectOp(')') } else throw ParseError
            is Tok.Name -> {
                CONSTANTS[t.name] ?: FUNCTIONS[t.name]?.let { f ->
                    expectOp('(')
                    f(expr()).also { expectOp(')') }
                } ?: throw ParseError
            }
        }
    }
}
