package net.cybercoretech.ghostdeck.search

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculatorTest {
    private fun eval(s: String) = Calculator.evaluate(s)

    @Test fun basicArithmetic() {
        assertEquals(322.0, eval("14*23")!!, 0.0)
        assertEquals(14.0, eval("2+3*4")!!, 0.0)
        assertEquals(9.0, eval("(1+2)*3")!!, 0.0)
        assertEquals(1024.0, eval("2^10")!!, 0.0)
        assertEquals(-9.0, eval("-3^2")!!, 0.0)
        assertEquals(6.0, eval("12 ÷ 4 × 2")!!, 0.0)
    }

    @Test fun percentages() {
        assertEquals(17.0, eval("20% of 85")!!, 1e-12)
        assertEquals(0.5, eval("50%")!!, 0.0)
    }

    @Test fun functionsAndConstants() {
        assertEquals("1.414213562", formatNumber(eval("sqrt(2)")!!))
        assertEquals(3.0, eval("round(2.5)")!!, 0.0)
        assertEquals(3.0, eval("log(1000)")!!, 1e-12)
        assertEquals("6.283185307", formatNumber(eval("2*pi")!!))
    }

    @Test fun notAnExpressionReturnsNull() {
        listOf("42", "pi", "spotify", "*", "2+", "10/0", "sqrt(-1)", "(1+2", "", "5 % 3", "timer 10m").forEach {
            assertNull("'$it'", eval(it))
        }
    }

    @Test fun formattingIgnoresTheDefaultLocale() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("8.04672", formatNumber(8.04672))
            assertEquals(11.0, eval("5.5*2")!!, 0.0)
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test fun formatTrimsZeros() {
        assertEquals("322", formatNumber(322.0))
        assertEquals("1e21", formatNumber(1e21))
        assertEquals("0", formatNumber(-0.0))
    }
}
