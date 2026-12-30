package dev.bhavyam.min.widgets

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PickTest {

    private val card = object : OwnWidget {
        override val kind = "card"
        override val title = "Card"
        override val spans = Spans(2, 1, 1, 1, 8, 6)
        override fun create(context: Context) = throw UnsupportedOperationException()
    }
    private val maker = Maker("Google Clock", listOf(Pick.Own(card, title = "Analogue"), Pick.Own(card, title = "World cities")))

    @Test fun aMakersNameFindsAllOfIt() {
        assertSame(maker, maker.matching(""))
        assertSame(maker, maker.matching("clock"))
    }

    @Test fun aWidgetsNameFindsJustThat() {
        assertEquals(listOf("World cities"), maker.matching("world")?.picks?.map { it.title })
        assertNull(maker.matching("weather"))
    }

    @Test fun sizesStayWithinWhatAWidgetCanBe() {
        val s = Spans(4, 2, minW = 2, minH = 1, maxW = 8, maxH = 4)
        assertEquals(2 to 1, s.nearest(1, 0, columns = 4))
        assertEquals(4 to 4, s.nearest(9, 9, columns = 4))
        assertEquals(1 to 2, s.nearest(5, 2, columns = 1))
    }
}
