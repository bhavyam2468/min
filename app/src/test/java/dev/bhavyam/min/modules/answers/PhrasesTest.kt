package dev.bhavyam.min.modules.answers

import dev.bhavyam.min.modules.answers.Phrases.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhrasesTest {
    private fun check(text: String, kind: Kind, subject: String) {
        val a = Phrases.of(text)!!
        assertEquals(kind, a.kind)
        assertEquals(subject, a.subject)
    }

    @Test fun waysOfAskingForAMeaning() {
        check("define mango", Kind.DEFINE, "mango")
        check("Mango meaning", Kind.DEFINE, "Mango")
        check("what does serendipity mean?", Kind.DEFINE, "serendipity")
        check("meaning of life", Kind.DEFINE, "life")
    }

    @Test fun waysOfAskingWikipediaAndTheAi() {
        check("who is Ada Lovelace", Kind.WIKI, "Ada Lovelace")
        check("what is a black hole?", Kind.WIKI, "a black hole")
        check("wiki Delhi", Kind.WIKI, "Delhi")
        check("ask why the sky is blue", Kind.ASK, "why the sky is blue")
    }

    @Test fun ordinaryQueriesAreNotPhrases() {
        assertNull(Phrases.of("mango"))
        assertNull(Phrases.of("define"))
        assertNull(Phrases.of("meaning"))
        assertNull(Phrases.of("whatsapp"))
    }
}
