package dev.bhavyam.min.modules.contacts

import android.telephony.PhoneNumberUtils
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import java.util.Locale

/**
 * A number that called or was called but is not a contact: the name the phone cached for it, or
 * the number itself. Typing any run of its digits finds it. It can be called back or messaged.
 */
internal class Caller(private val call: Call) : SearchItem {
    override val id = "caller:${call.phoneKey}"
    override val title = call.cachedName?.takeIf { it.isNotBlank() }
        ?: PhoneNumberUtils.formatNumber(call.number, Locale.getDefault().country) ?: call.number
    override val detail get() = call.describe(System.currentTimeMillis())
    override val keys = arrayOf(SearchKey(title), SearchKey(call.phoneKey))
    override val actions = listOf(Reach.call(call.number, "Call back"), Reach.text(call.number))
}
