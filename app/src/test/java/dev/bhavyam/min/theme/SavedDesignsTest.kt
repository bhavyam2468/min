package dev.bhavyam.min.theme

import dev.bhavyam.min.Globals
import dev.bhavyam.min.groups.HomeGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedDesignsTest {

    @Test
    fun savesDeduplicatesAndRemovesIncludingWhatsOnHome() {
        var persisted: List<SavedDesign> = emptyList()
        val store = SavedDesigns(emptyList()) { persisted = it.toList() }
        val base = Globals.DEFAULT_TOKENS
        val work = SavedDesign(base, listOf(HomeGroup("", listOf("app:com.slack/.Main#0", "app:com.gmail/.Main#0"))))
        val weekend = SavedDesign(base, listOf(HomeGroup("Weekend", listOf("app:com.spotify/.Main#0"))))

        assertEquals(0, store.save(work))
        // Same tokens with a different home is kept as a distinct design.
        assertEquals(1, store.save(weekend))
        // Saving the exact same tokens + home reuses its slot.
        assertEquals(0, store.save(work))
        assertEquals(2, store.size)
        assertEquals(listOf(work, weekend), persisted)
        assertEquals(1, store.indexOf(base, weekend.groups!!))

        assertTrue(store.remove(0))
        assertFalse(store.remove(5))
        assertEquals(listOf(weekend), store.all)
        assertEquals(listOf(weekend), persisted)
    }

    @Test
    fun evictsOldestPastCap() {
        val store = SavedDesigns(emptyList()) {}
        val base = Globals.DEFAULT_TOKENS
        for (i in 0..SavedDesigns.MAX_DESIGNS) {
            store.save(SavedDesign(base.copy(hue = i * 20f), emptyList()))
        }
        assertEquals(SavedDesigns.MAX_DESIGNS, store.size)
        assertEquals(-1, store.indexOf(base.copy(hue = 0f), emptyList()))
        assertEquals(0, store.indexOf(base.copy(hue = 20f), emptyList()))
    }
}
