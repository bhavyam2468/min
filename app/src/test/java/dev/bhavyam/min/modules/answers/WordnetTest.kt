package dev.bhavyam.min.modules.answers

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WordnetTest {

    @get:Rule val folder = TemporaryFolder()

    /** A `data.*` file under construction: each synset line begins with its own byte offset, as WordNet's do. */
    private class Data(private val type: Char) {
        private val text = StringBuilder("  1 license header\n  2 more header\n")

        fun add(word: String, gloss: String): Long {
            val offset = text.length.toLong()
            text.append("%08d 00 %c 01 %s 0 001 @ 00000001 n 0000 | %s\n".format(offset, type, word, gloss))
            return offset
        }

        fun write(dir: File, pos: Pos) = File(dir, "data.${pos.file}").writeText(text.toString())
    }

    private fun index(lemma: String, pos: Char, tagged: Int, vararg offsets: Long) =
        "$lemma $pos ${offsets.size} 1 @ ${offsets.size} $tagged ${offsets.joinToString(" ") { "%08d".format(it) }}  "

    private fun write(dir: File, name: String, vararg lines: String) = File(dir, name).writeText("  1 header\n" + lines.joinToString("") { "$it\n" })

    /** A small dictionary: dog (noun, verb), run, goose, good, a "running" noun, and the irregular forms. */
    private fun dictionary(): Wordnet {
        val dir = folder.newFolder("dict")
        val nouns = Data('n')
        val dogCreature = nouns.add("dog", "a domesticated canid; \"the dog barked\"")
        val dogPerson = nouns.add("dog", "a dull unattractive person")
        val dogDevice = nouns.add("dog", "a hinged catch")
        val dogFood = nouns.add("hot_dog", "a frankfurter")
        val gooseBird = nouns.add("goose", "a large waterbird with a long neck; \"a goose that was swimming across the whole of the lake before dusk\"")
        val runningSport = nouns.add("running", "the act of running as a sport")
        nouns.write(dir, Pos.NOUN)
        val verbs = Data('v')
        val dogFollow = verbs.add("dog", "go after with the intent to catch")
        val runMove = verbs.add("run", "move fast by using one's feet; \"don't run\"")
        verbs.write(dir, Pos.VERB)
        val adjectives = Data('a')
        val good = adjectives.add("good", "having desirable qualities")
        adjectives.write(dir, Pos.ADJECTIVE)
        Data('r').write(dir, Pos.ADVERB)

        write(dir, "index.noun", index("dog", 'n', 40, dogCreature, dogPerson, dogDevice), index("goose", 'n', 4, gooseBird), index("hot_dog", 'n', 0, dogFood), index("running", 'n', 2, runningSport))
        write(dir, "index.verb", index("dog", 'v', 1, dogFollow), index("run", 'v', 29, runMove))
        write(dir, "index.adj", index("good", 'a', 14, good))
        write(dir, "index.adv")
        write(dir, "noun.exc", "geese goose")
        write(dir, "verb.exc", "ran run", "running run")
        write(dir, "adj.exc", "better good", "worse bad")
        write(dir, "adv.exc", "best well")
        return Wordnet(dir)
    }

    private val wordnet by lazy { dictionary() }

    private fun summary(word: String) = wordnet.define(word)?.summary

    @Test fun listsSensesAcrossPartsOfSpeechMostCommonFirst() {
        assertEquals(
            "1. noun · a domesticated canid — “the dog barked”\n2. verb · go after with the intent to catch\n3. noun · a dull unattractive person",
            summary("dog"),
        )
    }

    @Test fun neverMoreThanThreeSenses() {
        assertEquals(3, wordnet.define("dog")!!.senses.size)
    }

    @Test fun titleIsTheWordItself() {
        assertEquals("dog", wordnet.define("dog")!!.word)
    }

    @Test fun capitalLettersDoNotMatter() {
        assertNotNull(wordnet.define("DoG"))
    }

    @Test fun pluralsFindTheirSingular() {
        assertEquals("dog", wordnet.define("dogs")!!.word)
    }

    @Test fun irregularNounsComeFromTheExceptionList() {
        val definition = wordnet.define("geese")!!
        assertEquals("goose", definition.word)
        assertEquals("1. noun · a large waterbird with a long neck", definition.summary)
    }

    @Test fun irregularVerbsComeFromTheExceptionList() {
        assertEquals("run", wordnet.define("ran")!!.word)
    }

    @Test fun theWordItselfOutranksItsBaseForm() {
        val definition = wordnet.define("running")!!
        assertEquals("running", definition.word)
        assertEquals("1. noun · the act of running as a sport", definition.summary!!.lines().first())
        assertEquals("2. verb · move fast by using one's feet — “don't run”", definition.summary.lines()[1])
    }

    @Test fun irregularAdjectivesResolveToTheirBase() {
        assertEquals("good", wordnet.define("better")!!.word)
    }

    @Test fun multiWordLemmasShowWithSpaces() {
        assertEquals("hot dog", wordnet.define("hot_dog")!!.word)
    }

    @Test fun unknownWordsAndWordsOnlyInTheHeaderHaveNoDefinition() {
        assertNull(summary("zzyzx"))
        assertNull(summary("license"))
        assertNull(summary("worse"))
    }

    @Test fun missingFilesAreNoDefinitionNotACrash() {
        assertNull(Wordnet(File(folder.root, "nowhere")).define("dog"))
    }
}
