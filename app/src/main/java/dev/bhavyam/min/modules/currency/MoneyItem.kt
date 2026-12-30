package dev.bhavyam.min.modules.currency

import dev.bhavyam.min.core.CopyAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/** A converted amount: the [title] is the result in its currency's symbol, the [detail] what was asked ("100 USD"). Enter copies the result. */
internal class MoneyItem(override val title: String, override val detail: String) : SearchItem {
    override val id = "answer:currency"
    override val keys = emptyArray<SearchKey>()
    override val actions = listOf(CopyAction.of { title })

    companion object {
        fun of(request: MoneyRequest, result: Double, target: String, locale: Locale) =
            MoneyItem(format(result, target, locale), "${plain(request.amount, locale)} ${request.from}")

        /** With the currency's symbol and usual digits, and a few more when the amount is under one unit (1 yen is $0.0067, not $0.01). */
        fun format(value: Double, code: String, locale: Locale): String {
            val currency = Currency.getInstance(code)
            return NumberFormat.getCurrencyInstance(locale).apply {
                this.currency = currency
                minimumFractionDigits = currency.defaultFractionDigits
                maximumFractionDigits = if (value != 0.0 && abs(value) < 1) max(currency.defaultFractionDigits, SMALL_DIGITS) else currency.defaultFractionDigits
            }.format(value)
        }

        private fun plain(value: Double, locale: Locale): String =
            NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(value)

        private const val SMALL_DIGITS = 4
    }
}
