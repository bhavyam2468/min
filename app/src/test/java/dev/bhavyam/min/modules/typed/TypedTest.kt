package dev.bhavyam.min.modules.typed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TypedTest {

    @Test fun phoneNumbersAreDigitsWithLightPunctuation() {
        assertEquals("9876543210", PhoneNumber.dialable("98765 43210"))
        assertEquals("+919876543210", PhoneNumber.dialable("+91 98765-43210"))
        assertEquals("02240001234", PhoneNumber.dialable("(022) 4000 1234"))
    }

    @Test fun sumsVersionsAndShortNumbersAreNotPhoneNumbers() {
        assertNull(PhoneNumber.dialable("2048"))
        assertNull(PhoneNumber.dialable("12*7"))
        assertNull(PhoneNumber.dialable("1.2.3456789"))
        assertNull(PhoneNumber.dialable("98765+43210"))
        assertNull(PhoneNumber.dialable("1234567890123456"))
        assertNull(PhoneNumber.dialable("call 9876543210"))
    }

    @Test fun emailAddresses() {
        assertTrue(EmailAddress.isAddress("someone@example.com"))
        assertTrue(EmailAddress.isAddress("first.last+tag@mail.co.in"))
        assertFalse(EmailAddress.isAddress("someone@example"))
        assertFalse(EmailAddress.isAddress("some one@example.com"))
        assertFalse(EmailAddress.isAddress("@example.com"))
    }

    @Test fun linksOpenWithTheirScheme() {
        assertEquals("https://google.com", WebLink.urlOf("google.com"))
        assertEquals("https://github.com/user/repo?tab=1", WebLink.urlOf("github.com/user/repo?tab=1"))
        assertEquals("https://www.example.museum", WebLink.urlOf("www.example.museum"))
        assertEquals("http://192.168.1.1:8080", WebLink.urlOf("http://192.168.1.1:8080"))
    }

    @Test fun fileNamesNumbersAndWordsAreNotLinks() {
        assertNull(WebLink.urlOf("notes.txt"))
        assertNull(WebLink.urlOf("v1.2"))
        assertNull(WebLink.urlOf("3.14"))
        assertNull(WebLink.urlOf("google com"))
        assertNull(WebLink.urlOf("https://"))
    }

    @Test fun coloursInEveryCommonForm() {
        assertEquals(0xFFFF8800.toInt(), ColourCode.parse("#ff8800"))
        assertEquals(0xFFFF8800.toInt(), ColourCode.parse("#F80"))
        assertEquals(0x80FF8800.toInt(), ColourCode.parse("#ff880080"))
        assertEquals(0xFFFF8800.toInt(), ColourCode.parse("rgb(255, 136, 0)"))
        assertEquals(0x80FF8800.toInt(), ColourCode.parse("rgba(255 136 0 / 0.5)"))
    }

    @Test fun notColours() {
        assertNull(ColourCode.parse("#ff880"))
        assertNull(ColourCode.parse("#gggggg"))
        assertNull(ColourCode.parse("ff8800"))
        assertNull(ColourCode.parse("rgb(300, 0, 0)"))
        assertNull(ColourCode.parse("#hashtag"))
    }

    @Test fun aColourIsWrittenEveryWay() {
        val orange = 0xFFFF8800.toInt()
        assertEquals("#FF8800", ColourCode.hex(orange))
        assertEquals("rgb(255, 136, 0)", ColourCode.rgb(orange))
        assertEquals("hsl(32, 100%, 50%)", ColourCode.hsl(orange))
        assertEquals("#FF880080", ColourCode.hex(0x80FF8800.toInt()))
        assertEquals("rgba(255, 136, 0, 0.5)", ColourCode.rgb(0x80FF8800.toInt()))
        assertEquals("hsl(0, 0%, 100%)", ColourCode.hsl(0xFFFFFFFF.toInt()))
    }
}
