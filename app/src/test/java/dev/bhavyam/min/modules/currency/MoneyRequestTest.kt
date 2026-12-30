package dev.bhavyam.min.modules.currency

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyRequestTest {

    private fun assertRequest(amount: Double, from: String, to: String?, text: String) {
        val r = MoneyRequest.parse(text) ?: error("not claimed: $text")
        assertEquals(text, Triple(amount, from, to), Triple(r.amount, r.from, r.to))
    }

    @Test
    fun withATarget() {
        assertRequest(100.0, "USD", "INR", "100 usd to inr")
        assertRequest(20.0, "USD", "EUR", "$20 in eur")
        assertRequest(100.0, "USD", "INR", "100 dollars to rupees")
        assertRequest(5.0, "EUR", "GBP", "5 euros = pounds")
        assertRequest(1000.0, "USD", "EUR", "1,000 usd to eur")
        assertRequest(2.5, "GBP", "JPY", "2.5 gbp into yen")
        assertRequest(10.0, "USD", "EUR", "10 us dollars as eur")
        assertRequest(7.0, "CAD", "USD", "7 canadian dollars to usd")
        assertRequest(3.0, "USD", "EUR", "3 usd to €")
    }

    @Test
    fun withoutATargetTheLocalOneIsMeant() {
        assertRequest(50.0, "EUR", null, "50 eur")
        assertRequest(5.0, "EUR", null, "€5")
        assertRequest(20.0, "EUR", null, "20€")
        assertRequest(99.0, "INR", null, "₹99")
        assertRequest(3.0, "JPY", null, "3 yen")
    }

    @Test
    fun anUncommonCodeNeedsATarget() {
        assertNull(MoneyRequest.parse("5 pen"))
        assertNull(MoneyRequest.parse("5 try"))
        assertRequest(5.0, "PEN", "USD", "5 pen to usd")
    }

    @Test
    fun notMoneyIsLeftAlone() {
        for (q in listOf("7", "usd", "usd to inr", "100 to 5", "5 pounds to kg", "5 km to mi", "10 min", "$20 eur", "0 usd", "100 usd to usd", "12*7", "5 apples")) {
            assertNull(q, MoneyRequest.parse(q))
        }
    }

    @Test
    fun currencyOfALocale() {
        assertEquals("INR", Currencies.ofLocale(Locale("en", "IN")))
        assertNull(Currencies.ofLocale(Locale("en")))
    }

    @Test
    fun formatsWithSymbolAndUsualDigits() {
        assertEquals("$100.00", MoneyItem.format(100.0, "USD", Locale.US))
        assertEquals("$0.0067", MoneyItem.format(0.0067, "USD", Locale.US))
        assertTrue(MoneyItem.format(1234.0, "JPY", Locale.US).none { it == '.' })
    }
}
