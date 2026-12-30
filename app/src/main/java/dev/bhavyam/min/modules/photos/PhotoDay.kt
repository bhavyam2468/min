package dev.bhavyam.min.modules.photos

import android.content.ContentUris
import android.content.Intent
import android.provider.MediaStore
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.core.RelativeTime
import dev.bhavyam.min.core.Thumbnail
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * The screenshots, or the photos, of one day: "Screenshots · Yesterday", "3 items". A day is one
 * result rather than one per image; opening it opens the newest of them. Found by what it is
 * (screenshot, photo), by its day as written (today, Monday, November) and by its title.
 */
internal class PhotoDay(
    private val kind: Shot.Kind,
    private val day: LocalDate,
    private val count: Int,
    private val newest: Shot,
    private val zone: ZoneId,
) : SearchItem {
    private val takenAt = newest.takenAt

    override val id = "photos:${kind.name.lowercase()}:$day"
    override val title get() = "${kind.plural} · ${RelativeTime.day(System.currentTimeMillis(), takenAt, zone)}"
    override val detail = if (count == 1) "1 item" else "$count items"
    override val keys = arrayOf(
        SearchKey(title),
        SearchKey("${kind.plural} ${kind.singular} ${relativeWord()} ${day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${day.month.getDisplayName(TextStyle.FULL, Locale.getDefault())}"),
    )
    override val actions = listOf(
        ItemAction(OPEN, "Open", Icons.image) { context, source ->
            val image = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, newest.id)
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(image, MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Launch.start(context, source, intent, TAG)
        },
    )

    /** The newest of them. */
    override val thumbnail = Thumbnail.of({ ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, newest.id) }, MIME)

    /** "today" or "yesterday" as of when the day was loaded; empty for older days. */
    private fun relativeWord(): String {
        val today = LocalDate.now(zone)
        return when (day) {
            today -> "today"
            today.minusDays(1) -> "yesterday"
            else -> ""
        }
    }

    companion object {
        /** Groups images (newest first) into days, newest day first, one result per kind per day. */
        fun group(shots: List<Shot>, zone: ZoneId = ZoneId.systemDefault()): List<PhotoDay> {
            class Run(val newest: Shot) { var count = 0 }
            val runs = LinkedHashMap<Pair<Shot.Kind, LocalDate>, Run>()
            for (shot in shots) {
                val day = Instant.ofEpochMilli(shot.takenAt).atZone(zone).toLocalDate()
                runs.getOrPut(shot.kind to day) { Run(shot) }.count++
            }
            return runs.map { (key, run) -> PhotoDay(key.first, key.second, run.count, run.newest, zone) }
        }

        private const val OPEN = "open"
        private const val MIME = "image/*"
        private const val TAG = "min/photos"
    }
}
