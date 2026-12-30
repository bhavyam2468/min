package dev.bhavyam.min.modules.answers

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Looks words up in the WordNet 3.1 files of [dir] (see [DictionaryInstall]) without loading them:
 * the exception list and index are bisected for the word, then the synsets it names are read from
 * the data file at their byte offsets. A lookup touches a few kilobytes and is meant for a
 * background thread.
 *
 * WordNet 3.1 © 2011 Princeton University, free to use and redistribute under its own permissive
 * license (https://wordnet.princeton.edu/license-and-commercial-use); the license text stays in the
 * header of every installed index file.
 */
internal class Wordnet(private val dir: File) {

    /** The meanings of [word] (any inflection of it), or null when it is not an English word or the files cannot be read. */
    fun define(word: String): Definition? = try {
        Files(dir).use { read(it, word.lowercase()) }
    } catch (_: IOException) {
        null
    }

    private fun read(files: Files, word: String): Definition? {
        val entries = Pos.entries
            .flatMap { pos ->
                Morphy.candidates(word, pos) { exceptions(files, pos, it) }
                    .mapNotNull { base -> files.sorted("index.${pos.file}").find(base)?.let { IndexEntry.parse(pos, it) } }
            }
            .sortedWith(compareByDescending<IndexEntry> { it.lemma == word }.thenByDescending { it.tagged })
        val first = entries.firstOrNull() ?: return null
        val senses = ArrayList<Sense>(MAX_SENSES)
        var round = 0
        while (senses.size < MAX_SENSES && entries.any { round < it.offsets.size }) {
            for (entry in entries) {
                if (senses.size == MAX_SENSES || round >= entry.offsets.size) continue
                val line = files.sorted("data.${entry.pos.file}").lineAt(entry.offsets[round])
                Sense.parse(entry.pos, line)?.let(senses::add)
            }
            round++
        }
        return if (senses.isEmpty()) null else Definition(first.lemma.replace('_', ' '), senses)
    }

    private fun exceptions(files: Files, pos: Pos, word: String): List<String> =
        files.sorted("${pos.file}.exc").find(word)?.split(' ')?.drop(1)?.filter { it.isNotEmpty() }.orEmpty()

    /** The files of one lookup, opened when first needed and closed together. */
    private class Files(private val dir: File) : Closeable {
        private val open = HashMap<String, SortedFile>()

        fun sorted(name: String): SortedFile = open.getOrPut(name) { SortedFile(RandomAccessFile(File(dir, name), "r")) }

        override fun close() = open.values.forEach(SortedFile::close)
    }

    /**
     * A line of an `index.*` file: `lemma pos synset_cnt p_cnt [pointer…] sense_cnt tagged_cnt
     * offset…`. Its offsets are in order of how common each meaning is; [tagged] counts how often the
     * lemma turned up in WordNet's tagged texts, which says how common it is among parts of speech.
     */
    private class IndexEntry(val pos: Pos, val lemma: String, val tagged: Int, val offsets: List<Long>) {
        companion object {
            fun parse(pos: Pos, line: String): IndexEntry? {
                val fields = line.trim().split(' ')
                val pointers = fields.getOrNull(POINTER_COUNT)?.toIntOrNull() ?: return null
                val tagged = fields.getOrNull(POINTER_COUNT + pointers + 2)?.toIntOrNull() ?: return null
                val offsets = fields.drop(POINTER_COUNT + pointers + 3).mapNotNull(String::toLongOrNull)
                return IndexEntry(pos, fields[0], tagged, offsets)
            }

            /** Position of `p_cnt` among the fields. */
            private const val POINTER_COUNT = 3
        }
    }

    private companion object {
        const val MAX_SENSES = 3
    }
}
