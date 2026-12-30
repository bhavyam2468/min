package dev.bhavyam.min.modules.contacts

import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import android.provider.CallLog.Calls

/** The newest calls, newest first, read in one query; calls with no number (private callers) are left out. */
internal object CallLogReader {
    fun read(context: Context): List<Call> {
        val newest = Bundle().apply {
            putInt(ContentResolver.QUERY_ARG_LIMIT, LIMIT)
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(Calls.DATE))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
        }
        val projection = arrayOf(Calls.NUMBER, Calls.CACHED_NAME, Calls.TYPE, Calls.DATE)
        val out = ArrayList<Call>()
        context.contentResolver.query(Calls.CONTENT_URI, projection, newest, null)?.use { c ->
            while (c.moveToNext()) {
                val call = Call(c.getString(0) ?: continue, c.getString(1), c.getInt(2), c.getLong(3))
                if (call.phoneKey.isNotEmpty()) out += call
            }
        }
        return out
    }

    private const val LIMIT = 200
}
