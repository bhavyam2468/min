package dev.bhavyam.min.modules.typed

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import dev.bhavyam.min.core.CopyAction
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/** A typed email address: write to it, save it as a contact, or copy it. */
internal class EmailAddress : SearchItem {
    override val id = "typed:email"
    override var title = ""
        private set
    override val detail = "Email address"
    override val keys = emptyArray<SearchKey>()

    override val actions = listOf(
        ItemAction("write", "Write", Icons.mail) { context, source ->
            Launch.start(context, source, Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", title, null)), TAG)
        },
        ItemAction("save", "Add contact", Icons.person) { context, source ->
            val insert = Intent(ContactsContract.Intents.Insert.ACTION)
                .setType(ContactsContract.RawContacts.CONTENT_TYPE)
                .putExtra(ContactsContract.Intents.Insert.EMAIL, title)
            Launch.start(context, source, insert, TAG)
        },
        CopyAction.of { title },
    )

    /** Whether [text] is an email address; if so, this item now shows it. */
    fun read(text: String): Boolean {
        if (!isAddress(text)) return false
        title = text
        return true
    }

    companion object {
        /** Something@somewhere.tld, with no spaces. */
        fun isAddress(text: String) = '@' in text && text.length <= MAX_LENGTH && SHAPE.matches(text)

        private val SHAPE = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}")
        private const val MAX_LENGTH = 254
        private const val TAG = "min/typed"
    }
}
