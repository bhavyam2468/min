package dev.bhavyam.min.modules.currency

import java.util.Currency
import java.util.Locale

/**
 * What people call a currency: its ISO code, its symbol, or its name in everyday English. Codes
 * come from the platform's own ISO 4217 list; symbols and names are the few people actually type.
 */
internal object Currencies {

    /** The ISO code for what [word] names (already lowercase), or null. */
    fun codeOf(word: String): String? {
        SYMBOLS[word]?.let { return it }
        NAMES[word.removeSuffix("s")]?.let { return it }
        val code = word.uppercase(Locale.ROOT)
        return if (word.length == CODE_LENGTH && code in ISO) code else null
    }

    /**
     * Whether [code] is one to take for granted with nothing else said: "50 eur" is money, "5 pen"
     * is probably not. Any code may be converted when the target is named too.
     */
    fun isEveryday(code: String) = code in EVERYDAY

    /** The currency of the phone's region, if its locale has one. */
    fun ofLocale(locale: Locale): String? =
        try {
            Currency.getInstance(locale).currencyCode
        } catch (_: IllegalArgumentException) {
            null
        }

    private const val CODE_LENGTH = 3

    private val ISO: Set<String> = Currency.getAvailableCurrencies().mapTo(HashSet()) { it.currencyCode }

    private val SYMBOLS = mapOf(
        "$" to "USD", "€" to "EUR", "£" to "GBP", "¥" to "JPY", "₹" to "INR", "₩" to "KRW",
        "₽" to "RUB", "₺" to "TRY", "₫" to "VND", "₪" to "ILS", "₦" to "NGN", "฿" to "THB",
    )

    /** A regex character class that matches any one of the symbols. */
    val symbolClass: String = SYMBOLS.keys.joinToString("", "[", "]") { "\\" + it }

    /** Singular names; a plural is the name and an "s". */
    private val NAMES = mapOf(
        "dollar" to "USD", "buck" to "USD", "us dollar" to "USD", "canadian dollar" to "CAD", "australian dollar" to "AUD",
        "euro" to "EUR", "pound" to "GBP", "quid" to "GBP", "yen" to "JPY", "rupee" to "INR", "yuan" to "CNY",
        "renminbi" to "CNY", "franc" to "CHF", "swiss franc" to "CHF", "ruble" to "RUB", "rouble" to "RUB",
        "dirham" to "AED", "riyal" to "SAR", "baht" to "THB", "rand" to "ZAR",
    )

    private val EVERYDAY = setOf(
        "USD", "EUR", "GBP", "JPY", "CNY", "INR", "AUD", "CAD", "CHF", "NZD", "SEK", "NOK", "DKK",
        "KRW", "SGD", "HKD", "MXN", "BRL", "ZAR", "RUB", "AED", "SAR", "THB",
    )
}
