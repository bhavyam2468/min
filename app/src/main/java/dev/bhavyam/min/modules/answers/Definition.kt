package dev.bhavyam.min.modules.answers

/** One meaning of a word: what it is as a part of speech, in a line, with WordNet's first example if it has one. */
internal class Sense(val pos: Pos, val meaning: String, val example: String?) {

    companion object {
        /**
         * Reads a WordNet data line: everything up to a `|` is relations, after it comes the gloss,
         * `meaning; another wording; "an example"; "another"`. Only the first wording is kept: the
         * rest restate it at length. Null for a line that has no gloss.
         */
        fun parse(pos: Pos, line: String): Sense? {
            val gloss = line.substringAfter(GLOSS_START, "")
            if (gloss.isBlank()) return null
            val firstExample = gloss.indexOf(EXAMPLE_START)
            val meaning = (if (firstExample < 0) gloss else gloss.substring(0, firstExample)).substringBefore(WORDING_END).trim()
            if (firstExample < 0) return Sense(pos, meaning, null)
            val example = gloss.substring(firstExample + EXAMPLE_START.length).substringBefore('"').trim()
            return Sense(pos, meaning, example.ifEmpty { null })
        }

        private const val GLOSS_START = "| "
        private const val EXAMPLE_START = "; \""
        private const val WORDING_END = "; "
    }
}

/** What the dictionary knows of [word] (its base form): a few [senses], most common first. */
internal class Definition(val word: String, val senses: List<Sense>) {

    /** `1. noun · meaning` per line, with the example when it is short enough to read at a glance. */
    val summary: String = senses.withIndex().joinToString("\n") { (i, sense) ->
        val example = sense.example?.takeIf { it.length <= MAX_EXAMPLE }?.let { " — “$it”" }.orEmpty()
        "${i + 1}. ${sense.pos.label} · ${sense.meaning}$example"
    }

    private companion object {
        /** Longer examples turn a line into a paragraph. */
        const val MAX_EXAMPLE = 48
    }
}
