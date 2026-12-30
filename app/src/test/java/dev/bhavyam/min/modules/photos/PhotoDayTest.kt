package dev.bhavyam.min.modules.photos

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoDayTest {
    private val zone = ZoneId.of("UTC")
    private fun at(d: Int, h: Int) = ZonedDateTime.of(2026, 12, d, h, 0, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun kindsComeFromWhereTheyAreSaved() {
        assertEquals(Shot.Kind.SCREENSHOT, Shot.kindOf("Pictures/Screenshots/", "a.png"))
        assertEquals(Shot.Kind.SCREENSHOT, Shot.kindOf("DCIM/Screenshots/", "a.png"))
        assertEquals(Shot.Kind.SCREENSHOT, Shot.kindOf(null, "Screenshot_2026.png"))
        assertEquals(Shot.Kind.PHOTO, Shot.kindOf("DCIM/Camera/", "IMG_1.jpg"))
        assertNull(Shot.kindOf("Pictures/WhatsApp/", "IMG-1.jpg"))
    }

    @Test fun oneResultPerKindPerDay() {
        val shots = listOf(
            Shot(5, at(2, 20), Shot.Kind.PHOTO),
            Shot(4, at(2, 9), Shot.Kind.PHOTO),
            Shot(3, at(2, 8), Shot.Kind.SCREENSHOT),
            Shot(2, at(1, 22), Shot.Kind.PHOTO),
        )
        val days = PhotoDay.group(shots, zone)
        assertEquals(listOf("photos:photo:2026-12-02", "photos:screenshot:2026-12-02", "photos:photo:2026-12-01"), days.map { it.id })
        assertEquals(listOf("2 items", "1 item", "1 item"), days.map { it.detail })
    }
}
