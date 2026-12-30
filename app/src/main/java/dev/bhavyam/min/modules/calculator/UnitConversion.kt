package dev.bhavyam.min.modules.calculator

import dev.bhavyam.min.modules.calculator.Measure.Category.AREA
import dev.bhavyam.min.modules.calculator.Measure.Category.DATA
import dev.bhavyam.min.modules.calculator.Measure.Category.LENGTH
import dev.bhavyam.min.modules.calculator.Measure.Category.MASS
import dev.bhavyam.min.modules.calculator.Measure.Category.SPEED
import dev.bhavyam.min.modules.calculator.Measure.Category.TEMPERATURE
import dev.bhavyam.min.modules.calculator.Measure.Category.TIME
import dev.bhavyam.min.modules.calculator.Measure.Category.VOLUME
import java.util.Locale

/**
 * A unit of measure. Every unit knows how to reach its category's base unit (metre, gram, kelvin,
 * millilitre, square metre, metre per second, byte, second) as `value * factor + offset`; the
 * offset is only non-zero for temperatures.
 */
class Measure internal constructor(
    val symbol: String,
    val singular: String,
    val plural: String,
    val category: Category,
    internal val factor: Double,
    internal val offset: Double,
) {
    enum class Category { LENGTH, MASS, TEMPERATURE, VOLUME, AREA, SPEED, DATA, TIME }

    /** The display name that agrees with [value]: "1 mile", "2 miles". */
    fun name(value: Double): String = if (value == 1.0) singular else plural
}

/** [value] of [from] is [result] of [to]. */
class Conversion(val value: Double, val from: Measure, val result: Double, val to: Measure)

/**
 * Unit conversion for the search bar: `5km to mi`, `5 km in miles`, `100°F in °C`, `5 km = mi`,
 * or just `5 km`, which converts to the obvious partner (km↔mi, kg↔lb, °C↔°F, ...).
 *
 * Like the calculator it claims only what it is sure of. It needs a leading number and a known
 * unit; a unit with no obvious partner (`5 min`), a mix of categories (`5 km to kg`) or anything
 * unrecognised (`7zip`, `2048`, `c`) gives null. Names are matched case-insensitively, so `Mb` and
 * `mb` are both megabytes (bits are not supported). Where a name could mean two things the common
 * one wins: `m` metres, `min` minutes, `t` tonnes, `in` inches (a separator only between two
 * units). Data is 1000-based (`kb`) or 1024-based (`kib`); volumes are US; a year is 365.25 days.
 */
object UnitConversion {

    private val SEPARATORS = arrayOf(" to ", " in ", " as ", "=")
    private val WHITESPACE = Regex("\\s+")
    private const val FAHRENHEIT_STEP = 5.0 / 9.0
    private const val FREEZING_KELVIN = 273.15
    private const val FREEZING_FAHRENHEIT = 32.0

    private val byName = HashMap<String, Measure>()
    private val partnerOf = HashMap<Measure, Measure>()

    init {
        val mm = add(LENGTH, "mm", "millimeter", "millimeters", 1e-3, "millimetre", "millimetres")
        val cm = add(LENGTH, "cm", "centimeter", "centimeters", 1e-2, "centimetre", "centimetres")
        val m = add(LENGTH, "m", "meter", "meters", 1.0, "metre", "metres")
        val km = add(LENGTH, "km", "kilometer", "kilometers", 1e3, "kilometre", "kilometres")
        val inch = add(LENGTH, "in", "inch", "inches", 0.0254)
        val ft = add(LENGTH, "ft", "foot", "feet", 0.3048)
        val yd = add(LENGTH, "yd", "yard", "yards", 0.9144)
        val mi = add(LENGTH, "mi", "mile", "miles", 1609.344)
        val nmi = add(LENGTH, "nmi", "nautical mile", "nautical miles", 1852.0)

        val mg = add(MASS, "mg", "milligram", "milligrams", 1e-3)
        val g = add(MASS, "g", "gram", "grams", 1.0, "gramme", "grammes")
        val kg = add(MASS, "kg", "kilogram", "kilograms", 1e3, "kilo", "kilos")
        add(MASS, "t", "tonne", "tonnes", 1e6, "metric ton", "metric tons")
        val oz = add(MASS, "oz", "ounce", "ounces", 28.349523125)
        val lb = add(MASS, "lb", "pound", "pounds", 453.59237, "lbs")
        val st = add(MASS, "st", "stone", "stones", 6350.29318)

        val c = addTemperature("°C", "degree Celsius", "degrees Celsius", 1.0, FREEZING_KELVIN, "c", "celsius", "centigrade")
        val f = addTemperature(
            "°F", "degree Fahrenheit", "degrees Fahrenheit", FAHRENHEIT_STEP,
            FREEZING_KELVIN - FREEZING_FAHRENHEIT * FAHRENHEIT_STEP, "f", "fahrenheit",
        )
        addTemperature("K", "kelvin", "kelvins", 1.0, 0.0)

        val ml = add(VOLUME, "ml", "milliliter", "milliliters", 1.0, "millilitre", "millilitres")
        val l = add(VOLUME, "l", "liter", "liters", 1e3, "litre", "litres")
        val tsp = add(VOLUME, "tsp", "teaspoon", "teaspoons", 4.92892159375)
        val tbsp = add(VOLUME, "tbsp", "tablespoon", "tablespoons", 14.78676478125)
        val cup = add(VOLUME, "cup", "cup", "cups", 236.5882365)
        val floz = add(VOLUME, "fl oz", "fluid ounce", "fluid ounces", 29.5735295625, "floz")
        val pt = add(VOLUME, "pt", "pint", "pints", 473.176473)
        val qt = add(VOLUME, "qt", "quart", "quarts", 946.352946)
        val gal = add(VOLUME, "gal", "gallon", "gallons", 3785.411784)

        addArea(mm)
        val m2 = addArea(m, "square metre", "square metres")
        addArea(cm, "square centimetre", "square centimetres")
        val km2 = addArea(km, "square kilometre", "square kilometres")
        addArea(inch)
        val ft2 = addArea(ft)
        addArea(yd)
        val mi2 = addArea(mi)
        val ha = add(AREA, "ha", "hectare", "hectares", 1e4)
        val acre = add(AREA, "acre", "acre", "acres", 4046.8564224)

        val ms = add(SPEED, "m/s", "meter per second", "meters per second", 1.0, "metre per second", "metres per second", "mps")
        val kmh = add(
            SPEED, "km/h", "kilometer per hour", "kilometers per hour", 1.0 / 3.6,
            "kilometre per hour", "kilometres per hour", "kph", "kmh", "kmph", "km/hr",
        )
        val mph = add(SPEED, "mph", "mile per hour", "miles per hour", 0.44704, "mi/h", "mi/hr")
        val knot = add(SPEED, "kn", "knot", "knots", 1852.0 / 3600.0, "kt", "kts")
        add(SPEED, "ft/s", "foot per second", "feet per second", 0.3048, "fps")

        add(DATA, "B", "byte", "bytes", 1.0)
        add(DATA, "kB", "kilobyte", "kilobytes", 1e3)
        add(DATA, "MB", "megabyte", "megabytes", 1e6)
        add(DATA, "GB", "gigabyte", "gigabytes", 1e9)
        add(DATA, "TB", "terabyte", "terabytes", 1e12)
        add(DATA, "KiB", "kibibyte", "kibibytes", 1024.0)
        add(DATA, "MiB", "mebibyte", "mebibytes", 1024.0 * 1024)
        add(DATA, "GiB", "gibibyte", "gibibytes", 1024.0 * 1024 * 1024)
        add(DATA, "TiB", "tebibyte", "tebibytes", 1024.0 * 1024 * 1024 * 1024)

        add(TIME, "ms", "millisecond", "milliseconds", 1e-3, "msec", "msecs")
        add(TIME, "s", "second", "seconds", 1.0, "sec", "secs")
        add(TIME, "min", "minute", "minutes", 60.0, "mins")
        add(TIME, "h", "hour", "hours", 3600.0, "hr", "hrs")
        add(TIME, "d", "day", "days", 86400.0)
        add(TIME, "wk", "week", "weeks", 604800.0)
        add(TIME, "yr", "year", "years", 31557600.0)

        pair(km, mi)
        pair(kg, lb)
        pair(c, f)
        pair(cm, inch)
        pair(m, ft)
        pair(l, gal)
        pair(kmh, mph)
        pair(ft2, m2)
        pair(ha, acre)
        partnerOf[mm] = inch
        partnerOf[yd] = m
        partnerOf[nmi] = km
        partnerOf[g] = oz
        partnerOf[oz] = g
        partnerOf[mg] = g
        partnerOf[st] = kg
        partnerOf[knot] = kmh
        partnerOf[ms] = kmh
        pair(mi2, km2)
        for (small in arrayOf(ml, tsp, tbsp, cup, floz, pt)) partnerOf[small] = ml
        partnerOf[ml] = floz
        partnerOf[qt] = l
    }

    /** [input] as a conversion, or null if it is not clearly one. */
    fun convert(input: String): Conversion? {
        val text = WHITESPACE.replace(input.trim().lowercase(Locale.ROOT), " ")
        val end = numberEnd(text)
        if (end == 0) return null
        val value = text.substring(0, end).toDoubleOrNull() ?: return null
        val rest = text.substring(end).trim()
        return explicit(value, rest) ?: implicit(value, rest)
    }

    /** `unit <separator> unit`; every occurrence of a separator is tried, since `in` is also inches. */
    private fun explicit(value: Double, rest: String): Conversion? {
        for (separator in SEPARATORS) {
            var at = rest.indexOf(separator)
            while (at >= 0) {
                val from = byName[rest.substring(0, at).trim()]
                val to = byName[rest.substring(at + separator.length).trim()]
                if (from != null && to != null) return build(value, from, to)
                at = rest.indexOf(separator, at + 1)
            }
        }
        return null
    }

    /** A lone unit, converted to its obvious partner if it has one. */
    private fun implicit(value: Double, rest: String): Conversion? {
        val from = byName[rest] ?: return null
        val to = partnerOf[from] ?: return null
        return build(value, from, to)
    }

    private fun build(value: Double, from: Measure, to: Measure): Conversion? {
        if (from.category != to.category) return null
        val result = (value * from.factor + from.offset - to.offset) / to.factor
        return if (result.isFinite()) Conversion(value, from, result, to) else null
    }

    /** End of a leading `[+-]digits[.digits]` (or `.digits`), or 0 if there is no number. */
    private fun numberEnd(s: String): Int {
        val start = if (s.startsWith('-') || s.startsWith('+')) 1 else 0
        val whole = skipDigits(s, start)
        if (whole < s.length && s[whole] == '.') {
            val fraction = skipDigits(s, whole + 1)
            if (fraction > whole + 1) return fraction
        }
        return if (whole > start) whole else 0
    }

    private fun skipDigits(s: String, from: Int): Int {
        var i = from
        while (i < s.length && s[i] in '0'..'9') i++
        return i
    }

    /** Registers a unit under its symbol, both names and [aliases] (all lower-case). */
    private fun add(
        category: Measure.Category, symbol: String, singular: String, plural: String, factor: Double,
        vararg aliases: String,
    ): Measure = register(Measure(symbol, singular, plural, category, factor, 0.0), *aliases)

    private fun addTemperature(
        symbol: String, singular: String, plural: String, factor: Double, offset: Double, vararg aliases: String,
    ): Measure {
        val degree = symbol.lowercase(Locale.ROOT)
        return register(Measure(symbol, singular, plural, TEMPERATURE, factor, offset), degree, *aliases)
    }

    /** The area of a square of [side]: `m2`, `m²`, `sq m`, `sqm`, `square meters`, plus any spelling variants. */
    private fun addArea(side: Measure, vararg names: String): Measure {
        val s = side.symbol
        val area = Measure(s + "²", "square " + side.singular, "square " + side.plural, AREA, side.factor * side.factor, 0.0)
        return register(area, s + "2", "sq $s", "sq$s", "$s^2", *names)
    }

    private fun register(measure: Measure, vararg aliases: String): Measure {
        val names = (listOf(measure.symbol, measure.singular, measure.plural) + aliases).map { it.lowercase(Locale.ROOT) }
        for (name in names.distinct()) check(byName.put(name, measure) == null) { "duplicate unit name: $name" }
        return measure
    }

    private fun pair(a: Measure, b: Measure) {
        partnerOf[a] = b
        partnerOf[b] = a
    }
}
