package dev.bhavyam.min.modules.calculator

import java.math.BigDecimal
import java.math.MathContext
import java.util.Locale
import kotlin.math.E
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Calculator for the search bar: the user just types `12*7` or `15% of 80`, so [evaluate] must be
 * sure it is looking at maths before it answers.
 *
 * It claims an input only if it parses completely, contains something that computes (an operator,
 * `%`, `!`, a function, or a constant used with something else) and the result is finite. A bare
 * number (`42`, `-3`, `2048`), a bare constant (`e`), a name (`7zip`) and a half-typed sum (`2+`)
 * all give null, so an app called "2048" is never swallowed.
 *
 * Grammar, loosest first (recursive descent over one index, no tokens):
 *  - sum: terms joined by `+ -`. A `%` right after `+`/`-` is a share of the left side, as on a
 *    pocket calculator: `80 + 15%` is 92.
 *  - term: factors joined by `* / × ÷ ·`, by juxtaposition (`2(3+1)`, `2pi`), or by `of` after a
 *    percent (`15% of 80`). Two numbers side by side never multiply: `1 2` is not maths.
 *  - unary minus/plus, then power (`^`, right-associative, so `-2^2` is -4 and `2^3^2` is 512),
 *    then postfix `!` and `%`, then numbers, parentheses, constants and functions.
 *
 * Syntax errors travel as NaN, which poisons everything it touches, so no exceptions are needed.
 */
object Expression {

    private const val MAX_INPUT = 200
    private const val MAX_FACTORIAL = 170
    private const val PERCENT = 100.0
    private const val THOUSANDS_GROUP = 3
    private const val SIGNIFICANT_DIGITS = 10
    private const val SCIENTIFIC_FROM = 1e15
    private const val SCIENTIFIC_BELOW = 1e-6
    private const val MINUS = '−'
    private const val TIMES = '×'
    private const val DOT = '·'
    private const val DIVIDE = '÷'
    private const val ROOT = '√'
    private const val PI_SIGN = 'π'
    private const val END = '\u0000'

    /** Results this close to zero are floating-point leftovers, not answers. */
    private const val NOISE = 1e-15

    /** The value of [input], or null if it is not clearly a finite calculation. */
    fun evaluate(input: String): Double? {
        if (input.length > MAX_INPUT) return null
        return Parser(input).run()
    }

    /**
     * Display form: integers plain, otherwise up to [SIGNIFICANT_DIGITS] significant digits with
     * trailing zeros trimmed, and `1.23e21` style outside 1e-6..1e15. Always `.`, never grouped.
     */
    fun format(value: Double, significant: Int = SIGNIFICANT_DIGITS): String {
        if (!value.isFinite()) return value.toString()
        val magnitude = abs(value)
        return when {
            magnitude >= SCIENTIFIC_FROM || (magnitude != 0.0 && magnitude < SCIENTIFIC_BELOW) -> scientific(value)
            value == floor(value) -> value.toLong().toString()
            else -> BigDecimal(value).round(MathContext(significant)).stripTrailingZeros().toPlainString()
        }
    }

    private fun scientific(value: Double): String {
        val (mantissa, exponent) = String.format(Locale.ROOT, "%.${SIGNIFICANT_DIGITS - 1}e", value).split('e')
        return mantissa.trimEnd('0').trimEnd('.') + "e" + exponent.toInt()
    }

    private class Parser(private val s: String) {
        private var i = 0
        private var claimed = false // something computed, so this is maths and not a number or a name
        private var percent = false // the factor just parsed was exactly `n%`

        fun run(): Double? {
            val value = sum()
            skipSpace()
            if (peek() == '=') i++
            skipSpace()
            if (i != s.length || !claimed || !value.isFinite()) return null
            return if (abs(value) < NOISE) 0.0 else value // sin(pi) is 0, not 1.22e-16
        }

        private fun sum(): Double {
            var left = term()
            while (true) {
                skipSpace()
                val op = peek()
                if (op != '+' && op != '-' && op != MINUS) return left
                i++
                claimed = true
                val right = term()
                val operand = if (percent) left * right else right
                left = if (op == '+') left + operand else left - operand
                percent = false
            }
        }

        private fun term(): Double {
            var left = factor()
            while (true) {
                skipSpace()
                val op = peek()
                when {
                    op == '*' || op == TIMES || op == DOT -> { i++; left *= factor() }
                    op == '/' || op == DIVIDE -> { i++; left /= factor() }
                    percent && atWord("of") -> { i += "of".length; left *= factor() }
                    op == '(' || op == PI_SIGN || op == ROOT || op.isLetter() -> left *= factor()
                    else -> return left
                }
                claimed = true
                percent = false
            }
        }

        private fun factor(): Double {
            skipSpace()
            return when (peek()) {
                '-', MINUS -> { i++; -factor() }
                '+' -> { i++; factor() }
                else -> power()
            }
        }

        private fun power(): Double {
            val base = postfix()
            skipSpace()
            if (peek() != '^') return base
            i++
            claimed = true
            val result = base.pow(factor())
            percent = false
            return result
        }

        private fun postfix(): Double {
            var value = primary()
            percent = false
            while (true) {
                skipSpace()
                when (peek()) {
                    '!' -> { i++; claimed = true; value = factorial(value); percent = false }
                    '%' -> { i++; claimed = true; value /= PERCENT; percent = true }
                    else -> return value
                }
            }
        }

        private fun primary(): Double {
            skipSpace()
            val c = peek()
            return when {
                c.isAsciiDigit() || c == '.' -> number()
                c == '(' -> group()
                c == ROOT -> { i++; claimed = true; sqrt(argument()) }
                c == PI_SIGN -> { i++; PI }
                c.isLetter() -> word()
                else -> Double.NaN
            }
        }

        private fun group(): Double {
            i++
            val value = sum()
            skipSpace()
            if (peek() != ')') return Double.NaN
            i++
            return value
        }

        private fun word(): Double {
            val start = i
            while (peek().isLetter()) i++
            return when (val name = s.substring(start, i).lowercase(Locale.ROOT)) {
                "pi" -> PI
                "e" -> E
                else -> { claimed = true; call(name, argument()) }
            }
        }

        /** A function argument: a parenthesised group (so `sin(x)^2` squares the sine) or a bare factor (`sqrt 16`). */
        private fun argument(): Double {
            skipSpace()
            return if (peek() == '(') group() else factor()
        }

        private fun call(name: String, x: Double): Double = when (name) {
            "sqrt" -> sqrt(x)
            "sin" -> sin(x)
            "cos" -> cos(x)
            "tan" -> tan(x)
            "asin" -> asin(x)
            "acos" -> acos(x)
            "atan" -> atan(x)
            "ln" -> ln(x)
            "log" -> log10(x)
            "abs" -> abs(x)
            "round" -> sign(x) * floor(abs(x) + 0.5) // halves go away from zero
            "floor" -> floor(x)
            "ceil" -> ceil(x)
            else -> Double.NaN
        }

        private fun factorial(x: Double): Double {
            if (x < 0 || x > MAX_FACTORIAL || x != floor(x)) return Double.NaN
            var result = 1.0
            for (k in 2..x.toInt()) result *= k
            return result
        }

        /** Digits with optional `.fraction`; commas only as exact groups of three (`1,000`, never `1,00` or `1,0000`). */
        private fun number(): Double {
            val start = i
            val leading = digits()
            var grouped = false
            if (leading in 1..THOUSANDS_GROUP) {
                while (peek() == ',' && isGroup(i + 1)) {
                    i += 1 + THOUSANDS_GROUP
                    grouped = true
                }
            }
            if (peek() == '.') {
                i++
                digits()
            }
            val text = s.substring(start, i)
            return (if (grouped) text.replace(",", "") else text).toDoubleOrNull() ?: Double.NaN
        }

        private fun digits(): Int {
            val start = i
            while (peek().isAsciiDigit()) i++
            return i - start
        }

        /** Exactly [THOUSANDS_GROUP] digits start at [at], with no fourth one after them. */
        private fun isGroup(at: Int): Boolean {
            val end = at + THOUSANDS_GROUP
            if (end > s.length) return false
            for (k in at until end) if (!s[k].isAsciiDigit()) return false
            return end == s.length || !s[end].isAsciiDigit()
        }

        private fun atWord(word: String) = s.startsWith(word, i) &&
            (i + word.length == s.length || !s[i + word.length].isLetter())

        private fun skipSpace() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        private fun peek(): Char = if (i < s.length) s[i] else END

        private fun Char.isAsciiDigit() = this in '0'..'9'
    }
}
