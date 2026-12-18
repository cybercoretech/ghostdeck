package net.cybercoretech.ghostdeck.search

/** What a unit measures; only units of the same dimension convert. */
enum class Dimension { LENGTH, MASS, TEMPERATURE, VOLUME, SPEED, AREA, TIME, DATA }

/** One unit: its display [symbol], the lowercase [names] typed for it, and conversions to and from its dimension's base. */
data class UnitDef(
    val symbol: String,
    val names: List<String>,
    val dimension: Dimension,
    val toBase: (Double) -> Double,
    val fromBase: (Double) -> Double,
)

/** "5 mi in km": [amount] [from] converted to [result] [to]. */
data class Conversion(val amount: Double, val from: UnitDef, val to: UnitDef, val result: Double)

/** A fixed, offline unit table (design §5.6). No currency: rates would need the network. */
object Units {
    private fun linear(symbol: String, dimension: Dimension, factor: Double, vararg names: String) =
        UnitDef(symbol, listOf(symbol.lowercase()) + names, dimension, { it * factor }, { it / factor })

    private val TABLE: List<UnitDef> = listOf(
        // Length, base metre
        linear("mm", Dimension.LENGTH, 0.001, "millimeter", "millimetre"),
        linear("cm", Dimension.LENGTH, 0.01, "centimeter", "centimetre"),
        linear("m", Dimension.LENGTH, 1.0, "meter", "metre", "meters", "metres"),
        linear("km", Dimension.LENGTH, 1000.0, "kilometer", "kilometre", "kilometers", "kilometres"),
        linear("in", Dimension.LENGTH, 0.0254, "inch", "inches"),
        linear("ft", Dimension.LENGTH, 0.3048, "foot", "feet"),
        linear("yd", Dimension.LENGTH, 0.9144, "yard", "yards"),
        linear("mi", Dimension.LENGTH, 1609.344, "mile", "miles"),
        linear("nmi", Dimension.LENGTH, 1852.0, "nauticalmile"),
        // Mass, base kilogram
        linear("mg", Dimension.MASS, 1e-6, "milligram", "milligrams"),
        linear("g", Dimension.MASS, 0.001, "gram", "grams"),
        linear("kg", Dimension.MASS, 1.0, "kilogram", "kilograms", "kilo", "kilos"),
        linear("t", Dimension.MASS, 1000.0, "tonne", "tonnes"),
        linear("oz", Dimension.MASS, 0.028349523125, "ounce", "ounces"),
        linear("lb", Dimension.MASS, 0.45359237, "lbs", "pound", "pounds"),
        linear("st", Dimension.MASS, 6.35029318, "stone"),
        // Temperature, base Celsius
        UnitDef("°C", listOf("c", "celsius"), Dimension.TEMPERATURE, { it }, { it }),
        UnitDef("°F", listOf("f", "fahrenheit"), Dimension.TEMPERATURE, { (it - 32) * 5 / 9 }, { it * 9 / 5 + 32 }),
        UnitDef("K", listOf("k", "kelvin"), Dimension.TEMPERATURE, { it - 273.15 }, { it + 273.15 }),
        // Volume, base litre
        linear("ml", Dimension.VOLUME, 0.001, "milliliter", "millilitre"),
        linear("l", Dimension.VOLUME, 1.0, "liter", "litre", "liters", "litres"),
        linear("m³", Dimension.VOLUME, 1000.0, "m3"),
        linear("gal", Dimension.VOLUME, 3.785411784, "gallon", "gallons"),
        linear("qt", Dimension.VOLUME, 0.946352946, "quart", "quarts"),
        linear("cup", Dimension.VOLUME, 0.2365882365, "cups"),
        linear("fl oz", Dimension.VOLUME, 0.0295735295625, "floz"),
        // Speed, base metres per second
        linear("m/s", Dimension.SPEED, 1.0, "mps"),
        linear("km/h", Dimension.SPEED, 1 / 3.6, "kmh", "kph"),
        linear("mph", Dimension.SPEED, 0.44704),
        linear("kn", Dimension.SPEED, 1852.0 / 3600, "knot", "knots", "kt"),
        // Area, base square metre
        linear("m²", Dimension.AREA, 1.0, "m2", "sqm"),
        linear("km²", Dimension.AREA, 1e6, "km2"),
        linear("ft²", Dimension.AREA, 0.09290304, "ft2", "sqft"),
        linear("acre", Dimension.AREA, 4046.8564224, "acres"),
        linear("ha", Dimension.AREA, 10_000.0, "hectare", "hectares"),
        // Time, base second
        linear("s", Dimension.TIME, 1.0, "sec", "secs", "second", "seconds"),
        linear("min", Dimension.TIME, 60.0, "mins", "minute", "minutes"),
        linear("h", Dimension.TIME, 3600.0, "hr", "hrs", "hour", "hours"),
        linear("day", Dimension.TIME, 86_400.0, "d", "days"),
        linear("week", Dimension.TIME, 604_800.0, "wk", "weeks"),
        // Data, base byte: SI (×1000) and IEC (×1024) side by side
        linear("B", Dimension.DATA, 1.0, "byte", "bytes"),
        linear("kB", Dimension.DATA, 1e3),
        linear("MB", Dimension.DATA, 1e6),
        linear("GB", Dimension.DATA, 1e9),
        linear("TB", Dimension.DATA, 1e12),
        linear("KiB", Dimension.DATA, 1024.0),
        linear("MiB", Dimension.DATA, 1024.0 * 1024),
        linear("GiB", Dimension.DATA, 1024.0 * 1024 * 1024),
        linear("TiB", Dimension.DATA, 1024.0 * 1024 * 1024 * 1024),
    )

    private val BY_NAME: Map<String, UnitDef> = buildMap {
        TABLE.forEach { unit -> unit.names.forEach { name -> check(put(name, unit) == null) { "duplicate unit name $name" } } }
    }

    private val PATTERN = Regex("""^(-?\d+(?:\.\d+)?)\s*(\S+)\s+(?:in|to|as)\s+(\S+)$""", RegexOption.IGNORE_CASE)

    private fun unit(text: String): UnitDef? = BY_NAME[text.lowercase().removePrefix("°")]

    /** `<number> <unit> (in|to|as) <unit>`, or null when it doesn't parse or the units measure different things. */
    fun convert(text: String): Conversion? {
        val m = PATTERN.matchEntire(text.trim()) ?: return null
        val amount = m.groupValues[1].toDoubleOrNull() ?: return null
        val from = unit(m.groupValues[2]) ?: return null
        val to = unit(m.groupValues[3]) ?: return null
        if (from.dimension != to.dimension) return null
        return Conversion(amount, from, to, to.fromBase(from.toBase(amount)))
    }
}
