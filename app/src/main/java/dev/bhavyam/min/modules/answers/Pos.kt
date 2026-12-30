package dev.bhavyam.min.modules.answers

/**
 * The four parts of speech WordNet files its words under: [file] is the suffix of its `index.*`,
 * `data.*` and `*.exc` files, [label] what a definition calls it, and [endings] WordNet's
 * detachment rules (an ending, and what replaces it) for finding a word's base form.
 */
internal enum class Pos(val file: String, val label: String, val endings: List<Pair<String, String>>) {
    NOUN(
        "noun", "noun",
        listOf("s" to "", "ses" to "s", "xes" to "x", "zes" to "z", "ches" to "ch", "shes" to "sh", "men" to "man", "ies" to "y"),
    ),
    VERB(
        "verb", "verb",
        listOf("s" to "", "ies" to "y", "es" to "e", "es" to "", "ed" to "e", "ed" to "", "ing" to "e", "ing" to ""),
    ),
    ADJECTIVE("adj", "adjective", listOf("er" to "", "est" to "", "er" to "e", "est" to "e")),
    ADVERB("adv", "adverb", emptyList()),
}
