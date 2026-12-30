package dev.bhavyam.min.modules.contacts

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.view.View
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction

/**
 * The ways to reach a person, as actions. Phone, text and email come from the contact's own
 * numbers and addresses; messengers (WhatsApp, Telegram, Signal) add their own rows to each contact
 * they know, and opening one of those rows in its app starts that chat or call directly.
 */
internal object Reach {

    /** A messenger's contact row type, what it does, and which app opens it. */
    class Messenger(val mimeType: String, val id: String, val label: String, val packageName: String, val glyph: Icons.Icon)

    /** In the order a person's actions are offered (after call and text). */
    val MESSENGERS = listOf(
        Messenger("$ITEM/vnd.com.whatsapp.profile", "whatsapp", "WhatsApp", "com.whatsapp", Icons.chat),
        Messenger("$ITEM/vnd.com.whatsapp.voip.call", "whatsapp_call", "WhatsApp call", "com.whatsapp", Icons.phone),
        Messenger("$ITEM/vnd.com.whatsapp.video.call", "whatsapp_video", "WhatsApp video", "com.whatsapp", Icons.video),
        Messenger("$ITEM/vnd.com.whatsapp.w4b.profile", "w4b", "WhatsApp Business", "com.whatsapp.w4b", Icons.chat),
        Messenger("$ITEM/vnd.org.telegram.messenger.android.profile", "telegram", "Telegram", "org.telegram.messenger", Icons.send),
        Messenger("$ITEM/vnd.org.telegram.messenger.android.call", "telegram_call", "Telegram call", "org.telegram.messenger", Icons.phone),
        Messenger("$ITEM/vnd.org.thoughtcrime.securesms.contact", "signal", "Signal", "org.thoughtcrime.securesms", Icons.shield),
        Messenger("$ITEM/vnd.org.thoughtcrime.securesms.call", "signal_call", "Signal call", "org.thoughtcrime.securesms", Icons.phone),
    )

    /** Calls straight away when allowed to, otherwise opens the dialer with the number ready. */
    fun call(number: String, label: String = "Call") = ItemAction("call", label, Icons.phone) { context, source ->
        val direct = context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        start(context, source, Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    }

    fun text(number: String) = ItemAction("sms", "Message", Icons.message) { context, source ->
        start(context, source, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)))
    }

    fun email(address: String) = ItemAction("email", "Email", Icons.mail) { context, source ->
        start(context, source, Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", address, null)))
    }

    /** Opens the messenger's own row for this person: the chat, or the call, in that app. */
    fun messenger(m: Messenger, dataId: Long, handle: String? = null) = ItemAction(m.id, m.label, m.glyph) { context, source ->
        // WhatsApp's contact-row DATA1 holds the full JID ("919876543210@s.whatsapp.net"); opening
        // its send link directly with setPackage reliably lands in the chat on modern Android.
        val whatsappDigits = if (m.id == "whatsapp" || m.id == "w4b") {
            handle?.substringBefore('@')?.filter(Char::isDigit)?.takeIf { it.length >= MIN_WHATSAPP_DIGITS }
        } else {
            null
        }
        val intent = if (whatsappDigits != null) {
            Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$whatsappDigits"))
                .setPackage(m.packageName)
        } else {
            val row = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataId)
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(row, m.mimeType)
                .setPackage(m.packageName)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        start(context, source, intent)
    }

    /** The person's card in the contacts app: everything else about them. */
    fun card(contactId: Long, lookupKey: String) = ItemAction("card", "Contact", Icons.person) { context, source ->
        start(context, source, Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.getLookupUri(contactId, lookupKey)))
    }

    private fun start(context: Context, source: View?, intent: Intent) = Launch.start(context, source, intent, TAG)

    private const val ITEM = "vnd.android.cursor.item"
    private const val MIN_WHATSAPP_DIGITS = 7
    private const val TAG = "min/contacts"
}
