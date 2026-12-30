package dev.bhavyam.min.modules.places

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceRequestTest {

    private fun directions(text: String) = (PlaceRequest.parse(text) as? PlaceRequest.Directions ?: error("not directions: $text")).place

    @Test
    fun wayToAPlace() {
        assertEquals("Heathrow Airport", directions("directions to Heathrow Airport"))
        assertEquals("the station", directions("navigate to the station"))
        assertEquals("Central Park", directions("How to get to Central Park"))
        assertEquals("home", directions("how do i get to home"))
        assertEquals("MIT", directions("route to MIT"))
    }

    @Test
    fun placesNearby() {
        val r = PlaceRequest.parse("Coffee near me")
        assertTrue(r is PlaceRequest.Nearby)
        assertEquals("Coffee", r?.place)
        assertEquals("pizza", PlaceRequest.parse("pizza near me")?.place)
    }

    @Test
    fun notAPlaceRequestIsLeftAlone() {
        for (q in listOf("directions", "directions to", "directions to x", "near me", "x near me", "navigate", "maps", "who is near me", "nearby")) {
            val r = PlaceRequest.parse(q)
            if (q == "who is near me") assertEquals("who is", r?.place) else assertNull(q, r)
        }
    }
}
