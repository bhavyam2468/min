package dev.bhavyam.min.modules.answers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DefinitionTest {

    private fun sense(gloss: String) = Sense.parse(Pos.NOUN, "00001740 03 n 01 entity 0 003 ~ 00001930 n 0000 | $gloss")

    @Test fun glossWithoutExamples() {
        val sense = sense("that which is perceived to have its own distinct existence")!!
        assertEquals("that which is perceived to have its own distinct existence", sense.meaning)
        assertNull(sense.example)
    }

    @Test fun firstExampleIsKept() {
        val sense = sense("a domesticated canid; \"the dog barked\"; \"walk the dog\"")!!
        assertEquals("a domesticated canid", sense.meaning)
        assertEquals("the dog barked", sense.example)
    }

    @Test fun onlyTheFirstWordingIsKept() {
        assertEquals("small", sense("small; of little size; \"a little one\"")!!.meaning)
        assertEquals("small", sense("small; of little size")!!.meaning)
        assertEquals("a little one", sense("small; of little size; \"a little one\"")!!.example)
    }

    @Test fun linesWithoutAGlossAreNotSenses() {
        assertNull(Sense.parse(Pos.NOUN, "00001740 03 n 01 entity 0 000"))
        assertNull(sense("   "))
    }

    @Test fun summaryNumbersTheSenses() {
        val summary = Definition("run", listOf(Sense(Pos.VERB, "move fast", null), Sense(Pos.NOUN, "a score in baseball", null))).summary
        assertEquals("1. verb · move fast\n2. noun · a score in baseball", summary)
    }

    @Test fun onlyShortExamplesAreQuoted() {
        val short = "x".repeat(48)
        val long = "x".repeat(49)
        assertEquals("1. adjective · m — “$short”", Definition("w", listOf(Sense(Pos.ADJECTIVE, "m", short))).summary)
        assertEquals("1. adverb · m", Definition("w", listOf(Sense(Pos.ADVERB, "m", long))).summary)
    }
}
