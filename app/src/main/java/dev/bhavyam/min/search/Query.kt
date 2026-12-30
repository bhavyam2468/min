package dev.bhavyam.min.search

/** What the user typed: trimmed as typed (for display and answers) and [FuzzyMatcher.normalize]d (for matching). */
class Query(raw: CharSequence) {
    val text: String = raw.trim().toString()
    val normalized: String = FuzzyMatcher.normalize(text)
    val isEmpty get() = normalized.isEmpty()

    /** Whether it reads as writing (a note, a list) rather than a search. */
    val isWriting get() = isWriting(text)

    companion object {
        /** This many characters on one line is writing, not a search. */
        private const val WRITING_CHARS = 60

        /** Whether [text] is several lines, or one long run of words. */
        fun isWriting(text: CharSequence) = text.length >= WRITING_CHARS || text.contains('\n')
    }
}
