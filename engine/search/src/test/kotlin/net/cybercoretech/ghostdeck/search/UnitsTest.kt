package net.cybercoretech.ghostdeck.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnitsTest {
    private fun result(s: String) = Units.convert(s)!!.result

    @Test fun distance() {
        assertEquals(8.04672, result("5 mi in km"), 1e-9)
    }

    @Test fun temperature() {
        assertEquals(22.2222222, result("72f in c"), 1e-6)
        assertEquals(212.0, result("100 c to f"), 1e-9)
    }

    @Test fun dataSiVsIec() {
        assertEquals(1073.741824, result("1 GiB in MB"), 1e-6)
        assertEquals(953.6743164, result("1 GB in MiB"), 1e-6)
    }

    @Test fun speedAndMass() {
        assertEquals(62.13711922, result("100 km/h in mph"), 1e-6)
        assertEquals(2.204622622, result("1 kg in lb"), 1e-6)
    }

    @Test fun mismatchedOrUnknownIsNull() {
        listOf("5 mi in kg", "5 usd in eur", "mi in km", "5 mi").forEach { assertNull("'$it'", Units.convert(it)) }
    }
}
