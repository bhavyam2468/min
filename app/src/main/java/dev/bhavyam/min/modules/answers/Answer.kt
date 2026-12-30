package dev.bhavyam.min.modules.answers

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import dev.bhavyam.min.apps.LaunchOptions
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * An answer fetched for the query: a definition, a Wikipedia summary, or the AI's reply. Its
 * [detail] names where it came from (sources like Wikipedia ask to be credited). With a [link],
 * tapping opens the full page, with Copy as its other action; without one, tapping copies the answer.
 */
internal class Answer(
    source: String,
    override val title: String,
    override val summary: String,
    private val link: String?,
) : SearchItem {
    override val id = "answer:$source"
    override val detail = source
    override val keys = emptyArray<SearchKey>()
    override val actions = listOfNotNull(
        link?.let {
            ItemAction(OPEN, "Open", Icons.open) { context, source ->
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), LaunchOptions(source).bundle)
                } catch (e: ActivityNotFoundException) {
                    Log.w(TAG, "no browser for $it", e)
                }
            }
        },
        ItemAction(COPY, "Copy", Icons.copy, opens = false) { context, _ ->
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(title, summary))
        },
    )

    private companion object {
        const val OPEN = "open"
        const val COPY = "copy"
        const val TAG = "min/answers"
    }
}
