package dev.bhavyam.min.modules.typed

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import dev.bhavyam.min.core.CopyAction
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import java.util.Locale

/**
 * A typed phone number: call it (the dialer opens with it, so a slip of the thumb never rings
 * anyone), WhatsApp it when WhatsApp is here, text it, save it as a contact, or copy it. Shown the
 * way the phone's country writes numbers.
 */
internal class PhoneNumber(private val context: Context) : SearchItem {
    override val id = "typed:phone"
    override var title = ""
        private set
    override val detail = "Phone number"
    override val keys = emptyArray<SearchKey>()

    /** What is dialled: the digits, with a leading + when one was typed. */
    private var number = ""

    private val call = ItemAction("call", "Call", Icons.phone) { context, source ->
        Launch.start(context, source, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)), TAG)
    }
    private val whatsApp = ItemAction("whatsapp", "WhatsApp", Icons.chat) { context, source ->
        // wa.me wants the whole international number, without the +.
        val international = PhoneNumberUtils.formatNumberToE164(number, country) ?: number
        Launch.start(context, source, Intent(Intent.ACTION_VIEW, Uri.parse(WA_ME + international.removePrefix("+"))).setPackage(WHATSAPP), TAG)
    }
    private val message = ItemAction("sms", "Message", Icons.message) { context, source ->
        Launch.start(context, source, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)), TAG)
    }
    private val save = ItemAction("save", "Add contact", Icons.person) { context, source ->
        val insert = Intent(ContactsContract.Intents.Insert.ACTION)
            .setType(ContactsContract.RawContacts.CONTENT_TYPE)
            .putExtra(ContactsContract.Intents.Insert.PHONE, number)
        Launch.start(context, source, insert, TAG)
    }
    private val withWhatsApp = listOf(call, whatsApp, message, save, CopyAction.of { number })
    private val withoutWhatsApp = withWhatsApp - whatsApp
    private var hasWhatsApp = installed()

    override val actions get() = if (hasWhatsApp) withWhatsApp else withoutWhatsApp

    fun appsChanged() {
        hasWhatsApp = installed()
    }

    /** Whether [text] is a phone number; if so, this item now shows it. */
    fun read(text: String): Boolean {
        number = dialable(text) ?: return false
        title = PhoneNumberUtils.formatNumber(number, country) ?: text
        return true
    }

    private fun installed() = context.packageManager.getLaunchIntentForPackage(WHATSAPP) != null

    /** The phone's country, for writing numbers its way and finding the international form. */
    private val country by lazy {
        val telephony = context.getSystemService(TelephonyManager::class.java)
        val iso = telephony?.networkCountryIso?.ifEmpty { telephony.simCountryIso }.orEmpty()
        iso.ifEmpty { Locale.getDefault().country }.uppercase(Locale.ROOT)
    }

    companion object {
        /**
         * The number to dial if [text] is a phone number, else null: 8 to 15 digits, written with
         * spaces, dashes or brackets between them and at most a leading +. Nothing else — a letter,
         * a dot, an operator — and it is something else (a sum, a version, a name).
         */
        fun dialable(text: String): String? {
            var digits = 0
            for (i in text.indices) {
                val c = text[i]
                when {
                    c in '0'..'9' -> digits++
                    c == '+' && i == 0 -> Unit
                    c == ' ' || c == '-' || c == '(' || c == ')' -> Unit
                    else -> return null
                }
            }
            if (digits !in MIN_DIGITS..MAX_DIGITS) return null
            return text.filter { it in '0'..'9' || it == '+' }
        }

        private const val MIN_DIGITS = 8
        private const val MAX_DIGITS = 15
        private const val WHATSAPP = "com.whatsapp"
        private const val WA_ME = "https://wa.me/"
        private const val TAG = "min/typed"
    }
}
