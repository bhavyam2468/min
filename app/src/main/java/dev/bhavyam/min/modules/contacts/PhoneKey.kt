package dev.bhavyam.min.modules.contacts

/**
 * What two spellings of one phone number share: its last ten digits. "+91 98765 43210",
 * "09876543210" and "98765-43210" are the same line, so a contact and the call log meet on this.
 */
internal object PhoneKey {
    fun of(number: String): String = number.filter(Char::isDigit).takeLast(SIGNIFICANT_DIGITS)

    private const val SIGNIFICANT_DIGITS = 10
}
