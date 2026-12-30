package dev.bhavyam.min.modules.messages

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract.PhoneLookup
import android.provider.Telephony.Sms
import dev.bhavyam.min.settings.Permissions

/**
 * The newest conversations, read from the newest messages: each keeps the text of its last
 * [MESSAGES_PER_THREAD], to be found by. A conversation is named after the contact behind its
 * number when contacts are allowed, else the number (or sender name) itself.
 */
internal object SmsReader {

    private class Draft(val address: String, val time: Long) {
        val bodies = ArrayList<String>()
    }

    fun read(context: Context): List<MessageThread> {
        val newest = Bundle().apply {
            putInt(ContentResolver.QUERY_ARG_LIMIT, MAX_MESSAGES)
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(Sms.DATE))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
        }
        val projection = arrayOf(Sms.THREAD_ID, Sms.ADDRESS, Sms.DATE, Sms.BODY)
        val threads = LinkedHashMap<Long, Draft>()
        context.contentResolver.query(Sms.CONTENT_URI, projection, newest, null)?.use { c ->
            while (c.moveToNext()) {
                val body = c.getString(3) ?: continue
                val threadId = c.getLong(0)
                var draft = threads[threadId]
                if (draft == null) {
                    if (threads.size == MAX_THREADS) continue
                    val address = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    draft = Draft(address, c.getLong(2))
                    threads[threadId] = draft
                }
                if (draft.bodies.size < MESSAGES_PER_THREAD) draft.bodies += body.take(MAX_BODY_CHARS)
            }
        }
        val names = Permissions.isGranted(context, Manifest.permission.READ_CONTACTS)
        return threads.map { (id, d) -> MessageThread(id, d.address, if (names) contactName(context, d.address) else null, d.time, d.bodies) }
    }

    private fun contactName(context: Context, address: String): String? {
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address))
        return context.contentResolver.query(uri, arrayOf(PhoneLookup.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0)?.takeIf(String::isNotBlank) else null }
    }

    private const val MAX_MESSAGES = 1500
    private const val MAX_THREADS = 80
    private const val MESSAGES_PER_THREAD = 8
    private const val MAX_BODY_CHARS = 160
}
