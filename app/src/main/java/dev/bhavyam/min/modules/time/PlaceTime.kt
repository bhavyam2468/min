package dev.bhavyam.min.modules.time

/**
 * Finds the place in a question about its time: "tokyo time", "time in london", "what time is it
 * in nyc", or just a zone abbreviation, "pst". A place alone ("tokyo") is not a question, so
 * typing a name never hides the app or contact of that name.
 */
internal object PlaceTime {

    /** [text] is the normalized query. */
    fun find(text: String): Place? {
        if (text.length <= MAX_ABBREVIATION) ZoneAbbreviations.find(text)?.let { return it }
        if ("time" !in text) return null // cheap no for every name typed
        val phrase = (ASKING.matchEntire(text) ?: NAMED.matchEntire(text))?.groupValues?.get(1) ?: return null
        return CityTable.find(phrase) ?: ZoneAbbreviations.find(phrase)
    }

    private const val MAX_ABBREVIATION = 4

    /** "time in london", "what's the time in london", "time london". */
    private val ASKING = Regex("""^(?:(?:what(?:'s| is)|what|current|local|the) )*time(?: is it)?(?: now)?\s+(?:(?:in|at|for) )?(.+?)\s*\??$""")

    /** "london time", "london local time now". */
    private val NAMED = Regex("""^(.+?)\s+(?:local )?time(?: now)?\s*\??$""")
}
