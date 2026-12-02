package com.galaxyrio.gracelauncher.data

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.pow

/**
 * A small arithmetic evaluator for search, so typing an expression like
 * "2 + 2" or "(12.5 * 3) - 4" shows its result as a search row.
 *
 * This is a hand-written tokenizer and recursive-descent parser, not a
 * script engine: the only things it can do are the arithmetic below, so a
 * query can never run code. Anything that is not a complete, valid
 * expression returns null and search behaves as if it was never typed.
 *
 * Supported: + - * / % (modulo) ^ (power), parentheses, unary minus,
 * decimals, scientific notation (1e3), and the × ÷ − symbols keyboards
 * offer as alternatives.
 */
object Calculator {

    /** Returns the formatted result, or null when [input] is not an arithmetic expression. */
    fun evaluate(input: String): String? {
        val normalized = input.trim()
            .replace('×', '*').replace('x', '*').replace('X', '*')
            .replace('÷', '/').replace('−', '-')
        // Only arithmetic characters, at least one digit and one operator,
        // and not just a bare number (typing "2048" is a search, not a sum).
        if (normalized.isEmpty() || !normalized.all { it in "0123456789.eE+-*/%^() " }) return null
        if (!normalized.any { it.isDigit() }) return null
        if (!normalized.any { it in "+-*/%^" }) return null
        if (normalized.all { it.isDigit() || it == '.' || it == ' ' }) return null
        // A hyphen or slash with no space on either side and no other
        // operator is a phone number or a date, not a sum: "555-1234",
        // "2026-12-01" and "12/25" must keep searching instead of showing
        // a bogus result in first place. "2 - 3", "10/2*3" and "(2-3)"
        // still calculate.
        val chars = normalized.toList()
        val hasOtherOperator = normalized.any { it in "+*%^()" }
        if (!hasOtherOperator) {
            val hasBareMinusOrSlash = chars.indices.any { i -> chars[i] == '-' || chars[i] == '/' }
            val hasSpacedMinusOrSlash = chars.indices.any { i ->
                (chars[i] == '-' || chars[i] == '/') &&
                    ((i > 0 && chars[i - 1] == ' ') || (i + 1 < chars.size && chars[i + 1] == ' '))
            }
            if (hasBareMinusOrSlash && !hasSpacedMinusOrSlash) return null
        }
        val tokens = runCatching { tokenize(normalized) }.getOrNull() ?: return null
        val value = runCatching { Parser(tokens).parse() }.getOrNull() ?: return null
        if (!value.isFinite()) return null
        return format(value)
    }

    private fun format(value: Double): String {
        if (value == 0.0) return "0"
        // Twelve significant digits, rendered without scientific notation:
        // 0.1 + 0.2 shows as 0.3, 1/100000000000 as 0.00000000001 instead
        // of 0, and large values keep their digits instead of binary noise.
        // BigDecimal rendering is locale-independent, so a comma-decimal
        // locale still shows 0.3, not 0,3.
        return BigDecimal.valueOf(value).round(MathContext(12)).stripTrailingZeros().toPlainString()
    }

    private sealed interface Token {
        data class Number(val value: Double) : Token
        data class Op(val char: Char) : Token
    }

    private fun tokenize(input: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var index = 0
        while (index < input.length) {
            val char = input[index]
            when {
                char == ' ' -> index++
                char.isDigit() || char == '.' -> {
                    var end = index
                    var dots = 0
                    while (end < input.length && (input[end].isDigit() || input[end] == '.')) {
                        if (input[end] == '.') dots++
                        end++
                    }
                    if (dots > 1) error("bad number")
                    // Scientific notation: 1e3, 2.5E-4. A bare "1e" or "1e+"
                    // is not a number.
                    if (end < input.length && (input[end] == 'e' || input[end] == 'E')) {
                        var expEnd = end + 1
                        if (expEnd < input.length && (input[expEnd] == '+' || input[expEnd] == '-')) expEnd++
                        if (expEnd < input.length && input[expEnd].isDigit()) {
                            while (expEnd < input.length && input[expEnd].isDigit()) expEnd++
                            end = expEnd
                        } else error("bad exponent")
                    }
                    tokens.add(Token.Number(input.substring(index, end).toDouble()))
                    index = end
                }
                char in "+-*/%^()" -> {
                    tokens.add(Token.Op(char))
                    index++
                }
                else -> error("unexpected character")
            }
        }
        return tokens
    }

    /** Precedence, lowest first: + - , then * / % , then unary minus, then ^ (right-associative). */
    private class Parser(private val tokens: List<Token>) {
        private var position = 0

        fun parse(): Double {
            val value = expression()
            if (position != tokens.size) error("trailing input")
            return value
        }

        private fun expression(): Double {
            var value = term()
            while (true) {
                when (peek()) {
                    '+' -> { consume(); value += term() }
                    '-' -> { consume(); value -= term() }
                    else -> return value
                }
            }
        }

        private fun term(): Double {
            var value = unary()
            while (true) {
                when (peek()) {
                    '*' -> { consume(); value *= unary() }
                    '/' -> { consume(); value /= unary() }
                    '%' -> { consume(); value %= unary() }
                    else -> return value
                }
            }
        }

        private fun factor(): Double {
            val base = primary()
            // Power binds tighter than unary minus, as in standard math:
            // -2^2 is -(2^2) = -4, while (-2)^2 is 4.
            return if (peek() == '^') {
                consume()
                // Right-associative: 2^3^2 is 2^(3^2).
                base.pow(unary())
            } else base
        }

        private fun unary(): Double {
            return when (peek()) {
                '-' -> { consume(); -unary() }
                '+' -> { consume(); unary() }
                else -> factor()
            }
        }

        private fun primary(): Double {
            return when (val token = next()) {
                is Token.Number -> token.value
                Token.Op('(') -> {
                    val value = expression()
                    if (next() != Token.Op(')')) error("missing closing parenthesis")
                    value
                }
                else -> error("expected number")
            }
        }

        private fun peek(): Char? = (tokens.getOrNull(position) as? Token.Op)?.char
        private fun next(): Token? = tokens.getOrNull(position++)
        private fun consume() { position++ }
    }
}
