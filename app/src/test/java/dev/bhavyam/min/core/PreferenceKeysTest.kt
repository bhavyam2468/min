package dev.bhavyam.min.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Settings and everything else min remembers share one preferences file, so no two may use the same
 * key: reading one as the other crashes at start. Read from the sources, where each key is written.
 */
class PreferenceKeysTest {

    private val sources = File("src/main/java/dev/bhavyam/min").walkTopDown().filter { it.extension == "kt" }.map { it.readText() }.toList()

    private fun keys(pattern: String, from: List<String>) = from.flatMap { text -> Regex(pattern).findAll(text).map { it.groupValues[1] } }

    @Test fun noTwoThingsShareAKey() {
        val settings = keys("""\b(?:Toggle|Choice|Feel|Text)\(\s*"([^"]+)"""", sources)
        val stores = keys("""const val KEY\w* = "([^"]+)"""", sources.filter { "prefs: SharedPreferences" in it }) + keys("""IdList\(prefs, "([^"]+)"""", sources)
        assertTrue("found no keys: the patterns are out of date", settings.size > 10 && stores.size > 5)
        assertEquals("shared", emptyList<String>(), (settings + stores).groupBy { it }.filter { it.value.size > 1 }.keys.toList())
    }
}
