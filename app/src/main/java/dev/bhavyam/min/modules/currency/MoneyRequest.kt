package dev.bhavyam.min.modules.currency

/**
 * An amount of money to convert, as typed: "100 usd to inr", "$20 in eur", "50 eur", "€5". With no
 * target ([to] is null) the phone's own currency is meant. Both currencies are ISO codes.
 */
internal class MoneyRequest(val amount: Double, val from: String, val to: String?) {

    companion object {
        /** [text] is the normalized query. */
        fun parse(text: String): MoneyRequest? {
            if (text.length > MAX_LENGTH || text.none(Char::isDigit)) return null // cheap no for every name typed
            val split = SEPARATOR.find(text)
            val (amount, from) = parseSource(if (split == null) text else text.substring(0, split.range.first)) ?: return null
            val to = if (split == null) null else Currencies.codeOf(text.substring(split.range.last + 1).trim()) ?: return null
            if (from == to || to == null && !Currencies.isEveryday(from)) return null
            return MoneyRequest(amount, from, to)
        }

        /** The amount and currency of "$20", "100 usd", "20€", "5 canadian dollars". */
        private fun parseSource(text: String): Pair<Double, String>? {
            val m = SOURCE.matchEntire(text) ?: return null
            val before = m.groups[PREFIX_SYMBOL]?.value
            val after = m.groups[SUFFIX_SYMBOL]?.value ?: m.groups[WORD]?.value
            if ((before == null) == (after == null)) return null // exactly one way of naming the currency
            val code = Currencies.codeOf(before ?: after!!) ?: return null
            val amount = m.groupValues[AMOUNT].replace(",", "").toDouble()
            return if (amount > 0) Pair(amount, code) else null
        }

        private const val MAX_LENGTH = 48

        // Groups of SOURCE.
        private const val PREFIX_SYMBOL = 1
        private const val AMOUNT = 2
        private const val SUFFIX_SYMBOL = 3
        private const val WORD = 4

        private val SEPARATOR = Regex("""\s+(?:to|in|into|as)\s+|\s*=\s*""")
        private val SOURCE = Regex("""^(?:(${Currencies.symbolClass})\s*)?(\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?)\s*(?:(${Currencies.symbolClass})|([a-z][a-z ]*))?$""")
    }
}
