package dev.bhavyam.min.modules.contacts

import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import dev.bhavyam.min.core.Share
import dev.bhavyam.min.core.Thumbnail
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * One person, however many ways there are to reach them: a call, a text, WhatsApp, Telegram,
 * Signal, an email. Search shows them once; their [actions] are the ways, and the one used most
 * with this person becomes the default. When they called (or were called) this week, the row says so.
 */
internal class Person(
    private val lookupKey: String,
    name: String,
    override val actions: List<ItemAction>,
    /** Their numbers as [PhoneKey]s, which is how the call log finds them. */
    val phoneKeys: Set<String>,
    private val lastCall: Call? = null,
) : SearchItem {
    override val id = "person:$lookupKey"
    override val title = name
    override val detail: String?
        get() {
            val now = System.currentTimeMillis()
            return lastCall?.takeIf { it.isRecent(now) }?.describe(now)
        }
    override val keys = arrayOf(SearchKey(name))
    override val isPerson get() = true
    override val thumbnail = Thumbnail { context, _ ->
        val person = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_LOOKUP_URI, lookupKey)
        ContactsContract.Contacts.openContactPhotoInputStream(context.contentResolver, person, false)?.use(BitmapFactory::decodeStream)
    }

    /** Their contact card. */
    override val share = Share.content(VCARD) { Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, lookupKey) }

    /** The same person, told when they last called. */
    fun seen(call: Call?) = Person(lookupKey, title, actions, phoneKeys, call)

    private companion object {
        const val VCARD = "text/x-vcard"
    }
}
