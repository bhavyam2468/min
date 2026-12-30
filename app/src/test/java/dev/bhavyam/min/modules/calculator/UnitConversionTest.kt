package dev.bhavyam.min.modules.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UnitConversionTest {

    private fun conv(input: String): Conversion = UnitConversion.convert(input) ?: error("not claimed: $input")

    private fun assertResult(expected: Double, input: String) = assertEquals(input, expected, conv(input).result, 1e-6)

    private fun assertUnclaimed(input: String) = assertNull(input, UnitConversion.convert(input))

    private fun assertPair(from: String, to: String, input: String) {
        val c = conv(input)
        assertEquals(input, from, c.from.symbol)
        assertEquals(input, to, c.to.symbol)
    }

    @Test
    fun separatorsAndSpacing() {
        assertResult(3.106856, "5km to mi")
        assertResult(3.106856, "5 km to mi")
        assertResult(3.106856, "5 km in miles")
        assertResult(3.106856, "5 km as mi")
        assertResult(3.106856, "5 km = mi")
        assertResult(3.106856, "5km=mi")
        assertResult(3.106856, "  5   KM   TO   MI  ")
        assertResult(1.5, "1.5 km to km")
        assertResult(0.0005, ".5 m to km")
        assertResult(-40.0, "-40 c to f")
    }

    @Test
    fun inIsBothInchesAndSeparator() {
        assertResult(2.54, "1 in to cm")
        assertResult(2.54, "1 in in cm")
        assertResult(2.54, "1in in cm")
        assertResult(2.54, "1 inch to cm")
        assertPair("in", "cm", "10 in")
    }

    @Test
    fun alonePicksTheObviousPartner() {
        assertPair("km", "mi", "5 km")
        assertPair("mi", "km", "5 mi")
        assertPair("kg", "lb", "5 kg")
        assertPair("lb", "kg", "5 lb")
        assertPair("°C", "°F", "5 c")
        assertPair("°F", "°C", "5°f")
        assertPair("cm", "in", "5 cm")
        assertPair("m", "ft", "5 m")
        assertPair("ft", "m", "5 ft")
        assertPair("l", "gal", "5 l")
        assertPair("gal", "l", "5 gal")
        assertPair("km/h", "mph", "5 km/h")
        assertPair("mph", "km/h", "5 mph")
        assertPair("ha", "acre", "5 ha")
        assertPair("ft²", "m²", "5 ft2")
    }

    @Test
    fun noPartnerIsNotClaimed() {
        assertUnclaimed("5 min")
        assertUnclaimed("5 h")
        assertUnclaimed("5 s")
        assertUnclaimed("5 gb")
        assertUnclaimed("5 t")
        assertUnclaimed("5 k")
    }

    @Test
    fun lengthValues() {
        assertResult(1000.0, "1 km to m")
        assertResult(12.0, "1 ft to in")
        assertResult(3.0, "1 yd to ft")
        assertResult(1.852, "1 nmi to km")
        assertResult(25.4, "1 in to mm")
        assertResult(0.01, "1 cm to m")
        assertResult(1.0, "1 meters to metres")
    }

    @Test
    fun massValues() {
        assertResult(1000.0, "1 kg to g")
        assertResult(2.204623, "1 kg to lb")
        assertResult(28.349523, "1 oz to g")
        assertResult(14.0, "1 st to lb")
        assertResult(1000.0, "1 t to kg")
        assertResult(1000.0, "1 tonne to kg")
        assertResult(1000.0, "1 g to mg")
    }

    @Test
    fun temperatureValues() {
        assertResult(32.0, "0 c to f")
        assertResult(212.0, "100°C to °F")
        assertResult(37.777778, "100 f to c")
        assertResult(37.777778, "100°F in °C")
        assertResult(273.15, "0 celsius to kelvin")
        assertResult(-273.15, "0 k to c")
        assertResult(-459.67, "0 k to f")
        assertResult(41.0, "5 c to f")
        assertResult(-17.777778, "0 fahrenheit to centigrade")
    }

    @Test
    fun volumeValues() {
        assertResult(3.785412, "1 gal to l")
        assertResult(4.0, "1 gal to qt")
        assertResult(2.0, "1 qt to pt")
        assertResult(2.0, "1 pt to cup")
        assertResult(16.0, "1 pt to floz")
        assertResult(3.0, "1 tbsp to tsp")
        assertResult(1000.0, "1 litre to ml")
        assertResult(1000.0, "1 liter to millilitres")
    }

    @Test
    fun areaForms() {
        assertResult(10000.0, "1 m2 to cm2")
        assertResult(10000.0, "1 m² to cm²")
        assertResult(10000.0, "1 sq m to sq cm")
        assertResult(10.763910, "1 sqm to sqft")
        assertResult(10.763910, "1 square meters to square feet")
        assertResult(1000000.0, "1 km² to m²")
        assertResult(10000.0, "1 hectare to sqm")
        assertResult(43560.0, "1 acre to sq ft")
        assertResult(1.0, "1 sq in to in2")
        assertResult(640.0, "1 sq mi to acres")
    }

    @Test
    fun speedValues() {
        assertResult(3.6, "1 m/s to km/h")
        assertResult(1.609344, "1 mph to kph")
        assertResult(1.852, "1 knot to kmh")
        assertResult(0.621371, "1 km/h to mph")
        assertResult(1.0, "1 miles per hour to mph")
    }

    @Test
    fun dataIsThousandsOrBinary() {
        assertResult(1000.0, "1 kb to b")
        assertResult(1000.0, "1 gb to mb")
        assertResult(1024.0, "1 kib to b")
        assertResult(1024.0, "1 gib to mib")
        assertResult(1.0, "1000 mb to gb")
        assertResult(1.073742, "1 gib to gb")
    }

    @Test
    fun dataCaseDoesNotMatter() {
        assertPair("MB", "GB", "1 Mb to Gb")
        assertPair("MB", "GB", "1 MB to GB")
        assertPair("MB", "GB", "1 mb to gb")
    }

    @Test
    fun timeValues() {
        assertResult(1000.0, "1 s to ms")
        assertResult(60.0, "1 min to s")
        assertResult(60.0, "1 hour to min")
        assertResult(24.0, "1 day to hours")
        assertResult(7.0, "1 week to days")
        assertResult(365.25, "1 year to days")
    }

    @Test
    fun ambiguousNames() {
        assertPair("m", "ft", "5 m")
        assertPair("min", "s", "5 min to s")
        assertPair("t", "kg", "5 t to kg")
        assertPair("°C", "°F", "5 c to f")
        assertPair("mi", "m", "5 mi to m")
    }

    @Test
    fun spellingsAndPlurals() {
        assertResult(1000.0, "1 kilometre to metres")
        assertResult(1000.0, "1 kilometer to meters")
        assertResult(1000.0, "1 kilometers to meter")
        assertResult(1.0, "1 foot to feet")
    }

    @Test
    fun displayNamesAgreeWithTheValue() {
        val c = conv("1 mile to km")
        assertEquals("mile", c.from.name(c.value))
        assertEquals("kilometers", c.to.name(c.result))
        assertEquals("mile", conv("1 mile to mile").to.name(1.0))
        assertEquals("°C", conv("1 f to c").to.symbol)
    }

    @Test
    fun resultCarriesTheInput() {
        val c = conv("5 km to mi")
        assertEquals(5.0, c.value, 0.0)
        assertNotNull(c.from)
        assertEquals("km", c.from.symbol)
        assertEquals("mi", c.to.symbol)
    }

    @Test
    fun crossCategoryIsNotClaimed() {
        assertUnclaimed("5 km to kg")
        assertUnclaimed("5 c to km")
        assertUnclaimed("5 gb to s")
        assertUnclaimed("5 m2 to m")
    }

    @Test
    fun nonConversionsAreNotClaimed() {
        assertUnclaimed("42")
        assertUnclaimed("2048")
        assertUnclaimed("7zip")
        assertUnclaimed("hello")
        assertUnclaimed("c")
        assertUnclaimed("km")
        assertUnclaimed("km to mi")
        assertUnclaimed("")
        assertUnclaimed("5")
        assertUnclaimed("5 km to")
        assertUnclaimed("5 km to mi please")
        assertUnclaimed("5 apples to oranges")
        assertUnclaimed("5 to c")
        assertUnclaimed("1 password")
        assertUnclaimed("5 km, 3 mi")
    }
}
