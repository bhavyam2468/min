package dev.bhavyam.min.modules.answers

import java.util.Locale

/**
 * The everyday ways of asking one source in particular, said in words rather than commands:
 * "define mango", "mango meaning", "what does mango mean" go to the dictionary; "who is Ada
 * Lovelace", "what is a black hole", "wiki Delhi" to Wikipedia; "ask why the sky is blue" to the
 * AI. A query put this way is answered whatever else matched, about the subject alone.
 */
internal object Phrases {

    enum class Kind { DEFINE, WIKI, ASK }

    /** Who [text] is addressed to and what about, or null when it is an ordinary query. */
    class Addressed(val kind: Kind, val subject: String)

    fun of(text: String): Addressed? {
        val t = text.trim().trimEnd('?', '.', '!').trim()
        val lower = t.lowercase(Locale.ROOT)
        for ((kind, before, after) in FORMS) {
            if (!lower.startsWith(before) || !lower.endsWith(after) || lower.length <= before.length + after.length) continue
            val subject = t.substring(before.length, t.length - after.length).trim()
            if (subject.isNotEmpty()) return Addressed(kind, subject)
        }
        return null
    }

    /** Which source, then the words before and after the subject. Longer forms come before the forms they start with. */
    private val FORMS = listOf(
        Triple(Kind.DEFINE, "what does ", " mean"),
        Triple(Kind.DEFINE, "what is the meaning of ", ""),
        Triple(Kind.DEFINE, "meaning of ", ""),
        Triple(Kind.DEFINE, "definition of ", ""),
        Triple(Kind.DEFINE, "define ", ""),
        Triple(Kind.DEFINE, "", " meaning"),
        Triple(Kind.DEFINE, "", " definition"),
        Triple(Kind.WIKI, "who is ", ""),
        Triple(Kind.WIKI, "who was ", ""),
        Triple(Kind.WIKI, "what is ", ""),
        Triple(Kind.WIKI, "what are ", ""),
        Triple(Kind.WIKI, "tell me about ", ""),
        Triple(Kind.WIKI, "wikipedia ", ""),
        Triple(Kind.WIKI, "wiki ", ""),
        Triple(Kind.ASK, "ask ai ", ""),
        Triple(Kind.ASK, "ask ", ""),
    )
}
