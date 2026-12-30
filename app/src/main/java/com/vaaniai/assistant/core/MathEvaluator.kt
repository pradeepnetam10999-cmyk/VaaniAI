package com.vaaniai.assistant.core

object MathEvaluator {

    /**
     * Safe recursive descent arithmetic evaluator for simple +, -, *, /, () voice calculations.
     */
    fun eval(expr: String): Double? {
        return try {
            val parser = Parser(expr.replace(" ", ""))
            val value = parser.parseExpression()
            if (parser.isAtEnd() && !value.isNaN() && !value.isInfinite()) value else null
        } catch (_: Exception) {
            null
        }
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= s.length

        private fun peek(): Char = if (pos < s.length) s[pos] else '\u0000'

        private fun eat(ch: Char): Boolean {
            if (peek() == ch) {
                pos++
                return true
            }
            return false
        }

        fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+') -> x + parseTerm()
                    eat('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                x = when {
                    eat('*') -> x * parseFactor()
                    eat('/') -> {
                        val d = parseFactor()
                        if (d == 0.0) throw ArithmeticException("Divide by zero")
                        x / d
                    }
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+')) return parseFactor()
            if (eat('-')) return -parseFactor()

            val start = pos
            val x: Double
            if (eat('(')) {
                x = parseExpression()
                if (!eat(')')) throw IllegalArgumentException("Missing ')'")
            } else if (peek().isDigit() || peek() == '.') {
                while (peek().isDigit() || peek() == '.') pos++
                x = s.substring(start, pos).toDouble()
            } else {
                throw IllegalArgumentException("Unexpected char: ${peek()}")
            }
            return x
        }
    }
}
