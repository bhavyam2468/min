package dev.bhavyam.min.modules.photos

import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import android.provider.MediaStore.Images.Media

/** The newest screenshots and camera photos (from the newest images saved), grouped by day. */
internal object PhotosReader {
    fun read(context: Context): List<PhotoDay> {
        val newest = Bundle().apply {
            putInt(ContentResolver.QUERY_ARG_LIMIT, LIMIT)
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(Media.DATE_ADDED))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
        }
        val projection = arrayOf(Media._ID, Media.DATE_TAKEN, Media.DATE_ADDED, Media.RELATIVE_PATH, Media.DISPLAY_NAME)
        val shots = ArrayList<Shot>()
        context.contentResolver.query(Media.EXTERNAL_CONTENT_URI, projection, newest, null)?.use { c ->
            while (c.moveToNext()) {
                val kind = Shot.kindOf(c.getString(3), c.getString(4)) ?: continue
                val taken = c.getLong(1).takeIf { it > 0 } ?: (c.getLong(2) * MS_PER_SECOND)
                shots += Shot(c.getLong(0), taken, kind)
            }
        }
        shots.sortByDescending { it.takenAt }
        return PhotoDay.group(shots)
    }

    private const val LIMIT = 500
    private const val MS_PER_SECOND = 1000L
}
