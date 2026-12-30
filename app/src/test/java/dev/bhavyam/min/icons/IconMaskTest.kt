package dev.bhavyam.min.icons

import dev.bhavyam.min.icons.IconMask.SIDE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconMaskTest {

    private val white = -1
    private val blue = 0xFF2040E0.toInt()

    /** A square of [ink] from [a] to [b] on [ground]. */
    private fun square(ink: Int, ground: Int, a: Int = 60, b: Int = 132) =
        IntArray(SIDE * SIDE) { if (it % SIDE in a until b && it / SIDE in a until b) ink else ground }

    private fun IconMask.Mark.at(x: Int, y: Int) = alpha[y * SIDE + x]

    @Test
    fun theDrawingIsKeptAndItsGroundIsNot() {
        val mark = IconMask.against(square(white, blue), IntArray(SIDE * SIDE) { blue })
        assertNotNull(mark)
        assertEquals(1f, mark!!.at(96, 96), 0.01f)
        assertEquals(0f, mark.at(5, 5), 0.01f)
        assertEquals(listOf(60, 60, 132, 132), listOf(mark.left, mark.top, mark.right, mark.bottom))
    }

    @Test
    fun aFlatPictureGivesUpItsMainColour() {
        val mark = IconMask.ofPicture(square(white, blue))
        assertNotNull(mark)
        assertTrue(mark!!.at(96, 96) > 0.9f)
        assertEquals(0f, mark.at(5, 5), 0.01f)
    }

    @Test
    fun aPictureWithAnOutlineKeepsIt() = assertEquals(1f, IconMask.ofPicture(square(blue, 0))!!.at(96, 96), 0.01f)

    @Test
    fun nothingToSeeIsNoMark() {
        assertNull(IconMask.ofPicture(IntArray(SIDE * SIDE) { blue }))
        assertNull(IconMask.ofShape(IntArray(SIDE * SIDE)))
    }
}
