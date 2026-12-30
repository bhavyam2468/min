package dev.bhavyam.min.groups

import dev.bhavyam.min.Globals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeGroupsTest {

    private var written: List<HomeGroup>? = null

    private fun groups(vararg g: HomeGroup) = HomeGroups(g.toList(), { written = it }, { true }, {})

    private fun ids(h: HomeGroups) = h.all.map { it.items }

    @Test
    fun placesIntoAGroupAtTheSlot() {
        val h = groups(HomeGroup("", listOf("a", "b")))
        h.place("x", Slot(0, 1))
        assertEquals(listOf(listOf("a", "x", "b")), ids(h))
        assertEquals(h.all, written)
    }

    @Test
    fun movingDownWithinAGroupLandsWhereItWasDropped() {
        val h = groups(HomeGroup("", listOf("a", "b", "c")))
        h.place("a", Slot(0, 2)) // dropped between b and c
        assertEquals(listOf(listOf("b", "a", "c")), ids(h))
    }

    @Test
    fun movingUpWithinAGroup() {
        val h = groups(HomeGroup("", listOf("a", "b", "c")))
        h.place("c", Slot(0, 0))
        assertEquals(listOf(listOf("c", "a", "b")), ids(h))
    }

    @Test
    fun theSlotPastTheLastGroupStartsANewOne() {
        val h = groups(HomeGroup("Apps", listOf("a")))
        h.place("x", Slot(1, 0))
        assertEquals(listOf(listOf("a"), listOf("x")), ids(h))
        assertEquals("", h.all[1].name)
    }

    @Test
    fun aGroupLeftEmptyGoesAway() {
        val h = groups(HomeGroup("One", listOf("a")), HomeGroup("Two", listOf("b")))
        h.place("a", Slot(1, 1))
        assertEquals(listOf(listOf("b", "a")), ids(h))
        assertEquals("Two", h.all[0].name)
    }

    @Test
    fun movingTheOnlyItemToANewGroup() {
        val h = groups(HomeGroup("One", listOf("a")), HomeGroup("Two", listOf("b")))
        h.place("b", Slot(2, 0))
        assertEquals(listOf(listOf("a"), listOf("b")), ids(h))
    }

    @Test
    fun addAppendsToTheFirstGroupOnce() {
        val h = groups()
        h.add("a")
        h.add("b")
        h.add("a")
        assertEquals(listOf(listOf("a", "b")), ids(h))
    }

    @Test
    fun removeAndLocate() {
        val h = groups(HomeGroup("", listOf("a", "b")), HomeGroup("", listOf("c")))
        assertEquals(Slot(1, 0), h.locate("c"))
        h.remove("c")
        assertNull(h.locate("c"))
        assertFalse("c" in h)
        assertTrue("a" in h)
        assertEquals(1, h.all.size)
    }

    @Test
    fun renameTrims() {
        val h = groups(HomeGroup("", listOf("a")))
        h.rename(0, "  Morning ")
        assertEquals("Morning", h.all[0].name)
    }

    @Test
    fun aGroupsLookChangesAloneAndGoesRound() {
        val h = groups(HomeGroup("", listOf("a")), HomeGroup("", listOf("b")))
        h.restyle(1) { it.copy(form = it.form.next) }
        assertEquals(listOf(RowForm.Names, RowForm.Both), h.all.map { it.form })
        h.restyle(1) { it.copy(form = it.form.next.next) }
        assertEquals(RowForm.Names, h.all[1].form)
        assertEquals(h.all, written)
    }

    @Test
    fun theOthersKeepWhatTheyWoreWhenTheFirstGroupChanges() {
        val own = GroupLook.of(Globals.DEFAULT_TOKENS).copy(size = 3f)
        val h = groups(HomeGroup("", listOf("a")), HomeGroup("", listOf("b")), HomeGroup("", listOf("c"), look = own))
        h.partLooks(Globals.DEFAULT_TOKENS)
        assertEquals(listOf(null, GroupLook.of(Globals.DEFAULT_TOKENS), own), h.all.map { it.look })
        assertEquals(3f, own.on(Globals.DEFAULT_TOKENS).appSize)
        h.shareLook()
        assertTrue(h.all.all { it.look == null })
    }

    @Test
    fun eachWayUpKeepsItsOwnLookAndTheSameThings() {
        val h = groups(HomeGroup("", listOf("a", "b")), HomeGroup("Work", listOf("c")))
        h.turn(true)
        h.restyle(1) { it.copy(form = RowForm.Icons) }
        h.add("d")
        h.turn(false)
        assertEquals(listOf(listOf("a", "b", "d"), listOf("c")), ids(h))
        assertEquals(RowForm.Names, h.all[1].form)
        h.remove("a")
        h.turn(true)
        assertEquals(listOf(listOf("b", "d"), listOf("c")), ids(h))
        assertEquals(RowForm.Icons, h.all[1].form)
    }
}
