package dev.bhavyam.min.modules.answers

/**
 * Finds the base forms a typed word may come from ("geese" → goose, "running" → run, "better" →
 * good), the way WordNet's own `morphy` does: a word listed in the exception lists is taken from
 * there; any other is tried with each detachment rule of its part of speech.
 */
internal object Morphy {

    /**
     * What [word] may be as a [pos], most likely first and always starting with [word] itself. Whether
     * each is a real word is for the index to say. [exceptions] lists the base forms the exception
     * list gives for a word.
     */
    fun candidates(word: String, pos: Pos, exceptions: (String) -> List<String>): List<String> {
        val result = arrayListOf(word)
        val listed = exceptions(word)
        if (listed.isNotEmpty()) {
            for (base in listed) if (base !in result) result += base
            return result
        }
        if (pos == Pos.NOUN && word.endsWith(DOUBLE_S)) return result
        for ((ending, replacement) in pos.endings) {
            if (word.length <= ending.length || !word.endsWith(ending)) continue
            val base = word.dropLast(ending.length) + replacement
            if (base !in result) result += base
        }
        return result
    }

    /** "glass", "class": already singular, though they end in s. */
    private const val DOUBLE_S = "ss"
}
