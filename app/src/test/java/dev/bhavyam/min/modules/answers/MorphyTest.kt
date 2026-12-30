package dev.bhavyam.min.modules.answers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MorphyTest {

    private val none = { _: String -> emptyList<String>() }

    private fun candidates(word: String, pos: Pos, exceptions: (String) -> List<String> = none) = Morphy.candidates(word, pos, exceptions)

    @Test fun theWordItselfComesFirst() {
        assertEquals("dogs", candidates("dogs", Pos.NOUN).first())
    }

    @Test fun nounEndings() {
        assertEquals(listOf("dogs", "dog"), candidates("dogs", Pos.NOUN))
        assertTrue(candidates("boxes", Pos.NOUN).contains("box"))
        assertTrue(candidates("churches", Pos.NOUN).contains("church"))
        assertTrue(candidates("women", Pos.NOUN).contains("woman"))
        assertTrue(candidates("cities", Pos.NOUN).contains("city"))
    }

    @Test fun wordsEndingInSsAreAlreadySingular() {
        assertEquals(listOf("glass"), candidates("glass", Pos.NOUN))
    }

    @Test fun verbEndings() {
        assertTrue(candidates("walked", Pos.VERB).contains("walk"))
        assertTrue(candidates("loved", Pos.VERB).contains("love"))
        assertTrue(candidates("walking", Pos.VERB).contains("walk"))
        assertTrue(candidates("making", Pos.VERB).contains("make"))
        assertTrue(candidates("carries", Pos.VERB).contains("carry"))
        assertTrue(candidates("goes", Pos.VERB).contains("go"))
    }

    @Test fun adjectiveEndings() {
        assertTrue(candidates("taller", Pos.ADJECTIVE).contains("tall"))
        assertTrue(candidates("largest", Pos.ADJECTIVE).contains("large"))
    }

    @Test fun adverbsHaveOnlyTheirExceptions() {
        assertEquals(listOf("quickly"), candidates("quickly", Pos.ADVERB))
    }

    @Test fun listedExceptionsReplaceTheRules() {
        val exceptions = { word: String -> if (word == "geese") listOf("goose") else emptyList() }
        assertEquals(listOf("geese", "goose"), candidates("geese", Pos.NOUN, exceptions))
    }

    @Test fun anEndingNeverEatsTheWholeWord() {
        assertEquals(listOf("ing"), candidates("ing", Pos.VERB))
        assertEquals(listOf("s"), candidates("s", Pos.NOUN))
    }

    @Test fun candidatesAreNotRepeated() {
        val exceptions = { _: String -> listOf("run", "run") }
        assertEquals(listOf("ran", "run"), candidates("ran", Pos.VERB, exceptions))
    }
}
