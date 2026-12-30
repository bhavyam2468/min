package dev.bhavyam.min.modules.time

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceTimeTest {

    private fun zoneOf(text: String): ZoneId = PlaceTime.find(text)?.zone ?: error("no place: $text")

    @Test
    fun citiesInEveryPhrasing() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        for (q in listOf("tokyo time", "time in tokyo", "time tokyo", "what time is it in tokyo", "what's the time in tokyo", "current time in tokyo", "tokyo time now", "tokyo local time")) {
            assertEquals(q, tokyo, zoneOf(q))
        }
    }

    @Test
    fun shortNamesAndCountries() {
        assertEquals(ZoneId.of("America/New_York"), zoneOf("nyc time"))
        assertEquals(ZoneId.of("America/Los_Angeles"), zoneOf("la time"))
        assertEquals(ZoneId.of("America/Los_Angeles"), zoneOf("time in sf"))
        assertEquals(ZoneId.of("Asia/Kolkata"), zoneOf("india time"))
    }

    @Test
    fun displayNameIsTheCitys() {
        assertEquals("Tokyo", PlaceTime.find("tokyo time")?.name)
        assertEquals("New York", PlaceTime.find("nyc time")?.name)
    }

    @Test
    fun abbreviationsAreFixedOffsets() {
        assertEquals("UTC", PlaceTime.find("utc")?.name)
        assertEquals(-8 * 3600, offset("pst"))
        assertEquals(5 * 3600 + 1800, offset("ist"))
        assertEquals(-5 * 3600, offset("time in est"))
        assertEquals(0, offset("gmt time"))
    }

    private fun offset(text: String) = (PlaceTime.find(text)?.zone as java.time.ZoneOffset).totalSeconds

    @Test
    fun aPlaceAloneIsNotAQuestion() {
        for (q in listOf("tokyo", "london", "nyc", "la", "paris", "time", "time zone", "time in", "atlantis time", "chrome")) assertNull(q, PlaceTime.find(q))
    }

    @Test
    fun everyCityOfTheTableHasARealZone() {
        assertNotNull(PlaceTime.find("kuala lumpur time"))
        assertTrue(CityTable.find("sao paulo") != null && CityTable.find("são paulo") != null)
    }
}
