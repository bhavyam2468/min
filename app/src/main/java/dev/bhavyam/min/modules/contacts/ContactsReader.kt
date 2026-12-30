package dev.bhavyam.min.modules.contacts

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Data
import dev.bhavyam.min.search.ItemAction

/**
 * The people you can reach, read in one pass over the contacts' data rows: numbers, email
 * addresses and messenger rows.
 */
internal object ContactsReader {

    /** What one contact's rows add up to, while reading. */
    private class Draft(val contactId: Long, val lookupKey: String, val name: String) {
        var number: String? = null
        var numberIsPrimary = false
        var email: String? = null
        val phoneKeys = HashSet<String>()
        val messengers = HashMap<String, Pair<Long, String?>>()

        fun build(): Person? {
            val actions = ArrayList<ItemAction>()
            number?.let {
                actions += Reach.call(it)
                actions += Reach.text(it)
            }
            for (m in Reach.MESSENGERS) messengers[m.mimeType]?.let { (dataId, handle) -> actions += Reach.messenger(m, dataId, handle) }
            email?.let { actions += Reach.email(it) }
            if (actions.isEmpty()) return null
            actions += Reach.card(contactId, lookupKey)
            return Person(lookupKey, name, actions, phoneKeys)
        }
    }

    fun read(context: Context): List<Person> {
        val byId = LinkedHashMap<Long, Draft>()
        val kinds = listOf(Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE) + Reach.MESSENGERS.map { it.mimeType }
        val selection = "${Data.MIMETYPE} IN (${kinds.joinToString(",") { "?" }})"
        val projection = arrayOf(Data._ID, Data.CONTACT_ID, Data.LOOKUP_KEY, Data.DISPLAY_NAME_PRIMARY, Data.MIMETYPE, Data.DATA1, Data.IS_SUPER_PRIMARY)
        context.contentResolver.query(Data.CONTENT_URI, projection, selection, kinds.toTypedArray(), "${Data.DISPLAY_NAME_PRIMARY} COLLATE NOCASE")
            ?.use { c ->
                while (c.moveToNext()) {
                    val contactId = c.getLong(1)
                    val lookupKey = c.getString(2) ?: continue
                    val name = c.getString(3)?.takeIf { it.isNotBlank() } ?: continue
                    val draft = byId.getOrPut(contactId) { Draft(contactId, lookupKey, name) }
                    val value = c.getString(5)
                    when (val mime = c.getString(4)) {
                        Phone.CONTENT_ITEM_TYPE -> if (value != null) {
                            draft.phoneKeys += PhoneKey.of(value)
                            if (draft.number == null || (c.getInt(6) != 0 && !draft.numberIsPrimary)) {
                                draft.number = value
                                draft.numberIsPrimary = c.getInt(6) != 0
                            }
                        }
                        Email.CONTENT_ITEM_TYPE -> if (draft.email == null) draft.email = value
                        else -> draft.messengers.putIfAbsent(mime, c.getLong(0) to value)
                    }
                }
            }
        return byId.values.mapNotNull { it.build() }
    }
}
