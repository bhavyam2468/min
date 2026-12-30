package dev.bhavyam.min.clock

import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class SkyTest {

    private val midnight = LocalDateTime.of(2026, 12, 29, 0, 0)

    private fun sky(code: Int, rainAt: IntRange = IntRange.EMPTY) = Sky(
        at = 0, celsius = 11.6f, code = code, from = midnight,
        hours = List(48) { if (it in rainAt) 61 else 1 },
        suns = listOf(midnight.plusHours(8), midnight.plusHours(16).plusMinutes(5), midnight.plusHours(32), midnight.plusHours(40)),
    )

    private fun read(form: Int, sky: Sky?, now: LocalDateTime = midnight.plusHours(14), is24: Boolean = false) =
        ClockText.piece(Piece(Field.Weather, form = form, text = "London"), now, is24, Locale.UK, sky)

    @Test
    fun readsADashUntilItIsKnown() = assertEquals("–°", read(0, null))

    @Test
    fun saysHowItIsNow() {
        assertEquals("12°", read(0, sky(0)))
        assertEquals("Clear", read(1, sky(0)))
        assertEquals("12° Rain", read(2, sky(61)))
        assertEquals("53°", sky(0).degrees(Locale.US))
    }

    @Test
    fun rainAheadComesBeforeTheSun() {
        assertEquals("Rain at 5", read(3, sky(1, 17..20)))
        assertEquals("Rain at 17:00", read(3, sky(1, 17..20), is24 = true))
        assertEquals("Dry at 7", read(3, sky(61, 12..18)))
    }

    @Test
    fun withADryDayAheadItIsTheSun() {
        assertEquals("Sunset 4:05", read(3, sky(1)))
        assertEquals("Sunrise 8", read(3, sky(1), midnight.plusHours(20)))
    }

    @Test
    fun pastItsForecastItSaysTheSkyAlone() = assertEquals("Clear", read(3, sky(1), midnight.plusHours(60)))
}
