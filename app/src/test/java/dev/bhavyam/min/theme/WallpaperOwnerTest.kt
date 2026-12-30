package dev.bhavyam.min.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperOwnerTest {

    @Test
    fun aWallpaperMinNeitherKnewNorPutUpIsTheUsers() {
        assertTrue(WallpaperSync.isUsers(id = 12, known = 11, own = 10))
        assertTrue(WallpaperSync.isUsers(id = 12, known = 11, own = 0))
    }

    @Test
    fun theOneMinKnewOrPutUpIsNot() {
        assertFalse(WallpaperSync.isUsers(id = 11, known = 11, own = 10))
        assertFalse(WallpaperSync.isUsers(id = 12, known = 11, own = 12))
    }

    @Test
    fun theOneThatWasThereBeforeMinIsNotNews() = assertFalse(WallpaperSync.isUsers(id = 12, known = null, own = 0))
}
