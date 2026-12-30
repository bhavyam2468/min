package dev.bhavyam.min.modules.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExpressionTest {

    private fun eval(input: String): Double = Expression.evaluate(input) ?: error("not claimed: $input")

    private fun assertValue(expected: Double, input: String) = assertEquals(input, expected, eval(input), 1e-9)

    private fun assertUnclaimed(input: String) = assertNull(input, Expression.evaluate(input))

    @Test
    fun basicOperators() {
        assertValue(5.0, "2+3")
        assertValue(-1.0, "2-3")
        assertValue(84.0, "12*7")
        assertValue(2.5, "5/2")
        assertValue(8.0, "2^3")
    }

    @Test
    fun symbolOperators() {
        assertValue(84.0, "12×7")
        assertValue(84.0, "12·7")
        assertValue(2.5, "5÷2")
        assertValue(-1.0, "2−3")
    }

    @Test
    fun precedenceAndAssociativity() {
        assertValue(14.0, "2+3*4")
        assertValue(20.0, "(2+3)*4")
        assertValue(512.0, "2^3^2")
        assertValue(-4.0, "-2^2")
        assertValue(0.25, "2^-2")
        assertValue(2.0, "8/4/1")
        assertValue(4.0, "10-3-3")
    }

    @Test
    fun unarySigns() {
        assertValue(1.0, "3+-2")
        assertValue(5.0, "3- -2")
        assertValue(5.0, "3++2")
        assertValue(-6.0, "-2*3")
    }

    @Test
    fun decimalsAndThousands() {
        assertValue(1.0, ".5+.5")
        assertValue(2.5, "1.25*2")
        assertValue(1001.0, "1,000+1")
        assertValue(1234567.0, "1,234,567+0")
        assertUnclaimed("1,00+1")
        assertUnclaimed("1,0000+1")
        assertUnclaimed("1,2")
        assertUnclaimed("1,000,00+1")
    }

    @Test
    fun percent() {
        assertValue(0.5, "50%")
        assertValue(12.0, "15% of 80")
        assertValue(12.0, "15%of80")
        assertValue(92.0, "80 + 15%")
        assertValue(68.0, "80 - 15%")
        assertValue(121.0, "100+10%+10%")
        assertValue(20.0, "200*10%")
        assertValue(82.0, "(80)+2.5%")
    }

    @Test
    fun implicitMultiplication() {
        assertValue(8.0, "2(3+1)")
        assertValue(21.0, "(1+2)(3+4)")
        assertValue(2 * Math.PI, "2pi")
        assertValue(2 * Math.PI, "2π")
        assertValue(4.0, "2sqrt4")
        assertUnclaimed("1 2")
    }

    @Test
    fun constants() {
        assertValue(Math.PI + 1, "pi+1")
        assertValue(Math.E * 2, "2*e")
        assertValue(Math.PI + 1, "π + 1")
        assertValue(Math.PI + 1, "PI+1")
    }

    @Test
    fun functions() {
        assertValue(4.0, "sqrt(16)")
        assertValue(4.0, "√16")
        assertValue(4.0, "√(16)")
        assertValue(4.0, "sqrt 16")
        assertValue(1.0, "sin(pi/2)")
        assertValue(-1.0, "cos(pi)")
        assertValue(1.0, "tan(pi/4)")
        assertValue(Math.PI / 2, "asin(1)")
        assertValue(0.0, "acos(1)")
        assertValue(Math.PI / 4, "atan(1)")
        assertValue(1.0, "ln(e)")
        assertValue(3.0, "log(1000)")
        assertValue(3.0, "abs(-3)")
        assertValue(3.0, "round(2.5)")
        assertValue(-3.0, "round(-2.5)")
        assertValue(2.0, "floor(2.9)")
        assertValue(3.0, "ceil(2.1)")
        assertValue(1.0, "sin(pi/2)^2")
        assertValue(5.0, "sqrt(16)+1")
        assertValue(4.0, "SQRT(16)")
    }

    @Test
    fun factorial() {
        assertValue(120.0, "5!")
        assertValue(6.0, "(1+2)!")
        assertValue(1.0, "0!")
        assertValue(7.257415615307994E306, "170!")
        assertUnclaimed("171!")
        assertUnclaimed("2.5!")
        assertUnclaimed("(0-1)!")
    }

    @Test
    fun trailingEqualsAndWhitespace() {
        assertValue(5.0, "2+3=")
        assertValue(5.0, "2+3 = ")
        assertValue(84.0, "  12 * 7  ")
        assertValue(5.0, "2 + 3")
        assertUnclaimed("=")
        assertUnclaimed("2+3==")
    }

    @Test
    fun bareNumbersAndNamesAreNotClaimed() {
        assertUnclaimed("42")
        assertUnclaimed("-3")
        assertUnclaimed("+3")
        assertUnclaimed("2048")
        assertUnclaimed("7zip")
        assertUnclaimed("hello")
        assertUnclaimed("e")
        assertUnclaimed("pi")
        assertUnclaimed("(5)")
        assertUnclaimed("")
        assertUnclaimed("   ")
        assertUnclaimed("3d")
        assertUnclaimed("2e3")
    }

    @Test
    fun incompleteOrInvalidIsNotClaimed() {
        assertUnclaimed("2+")
        assertUnclaimed("(")
        assertUnclaimed(")")
        assertUnclaimed("(2+3")
        assertUnclaimed("2+3)")
        assertUnclaimed("sin")
        assertUnclaimed("sin()")
        assertUnclaimed("foo(2)")
        assertUnclaimed("2 3+")
        assertUnclaimed("2**3")
        assertUnclaimed("12*7 apples")
    }

    @Test
    fun nonFiniteIsNotClaimed() {
        assertUnclaimed("1/0")
        assertUnclaimed("0/0")
        assertUnclaimed("sqrt(-1)")
        assertUnclaimed("ln(0)")
        assertUnclaimed("10^400")
        assertUnclaimed("asin(2)")
    }

    @Test
    fun overlongInputIsNotClaimed() {
        assertUnclaimed("1+".repeat(200) + "1")
        assertUnclaimed("(".repeat(100000))
    }

    @Test
    fun formatIntegers() {
        assertEquals("84", Expression.format(84.0))
        assertEquals("-7", Expression.format(-7.0))
        assertEquals("0", Expression.format(0.0))
        assertEquals("0", Expression.format(-0.0))
        assertEquals("999999999999999", Expression.format(999999999999999.0))
    }

    @Test
    fun formatDecimalsKeepTenSignificantDigits() {
        assertEquals("0.3", Expression.format(0.1 + 0.2))
        assertEquals("3.141592654", Expression.format(Math.PI))
        assertEquals("0.3333333333", Expression.format(1.0 / 3))
        assertEquals("-2.5", Expression.format(-2.5))
        assertEquals("1234567.891", Expression.format(1234567.891234))
        assertEquals("3", Expression.format(2.9999999999999996))
        assertEquals("0.000001", Expression.format(0.000001))
    }

    @Test
    fun formatScientificOutsideRange() {
        assertEquals("1.23e21", Expression.format(1.23e21))
        assertEquals("1e15", Expression.format(1e15))
        assertEquals("-4.5e30", Expression.format(-4.5e30))
        assertEquals("5e-7", Expression.format(5e-7))
        assertEquals("1.5e-10", Expression.format(1.5e-10))
    }
}
