package net.cybercoretech.ghostdeck.search

import java.math.BigDecimal
import java.math.MathContext

/**
 * [value] with at most 10 significant digits, no trailing zeros and `.` as the decimal mark whatever the
 * locale (BigDecimal never localises). `-0` shows as `0`; exponents of 21 and up or -7 and down use `e`.
 */
fun formatNumber(value: Double): String {
    if (value == 0.0) return "0"
    if (!value.isFinite()) return value.toString()
    val bd = BigDecimal(value).round(MathContext(10)).stripTrailingZeros()
    val exponent = bd.precision() - bd.scale() - 1
    if (exponent >= 21 || exponent <= -7) {
        return bd.movePointLeft(exponent).stripTrailingZeros().toPlainString() + "e" + exponent
    }
    return bd.toPlainString()
}
