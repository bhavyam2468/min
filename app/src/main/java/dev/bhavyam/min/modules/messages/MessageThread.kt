package dev.bhavyam.min.modules.messages

import android.content.Intent
import android.net.Uri
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.core.RelativeTime
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * One text conversation, found by who it is with (their name, else their number) or by what was
 * said: every typed word that starts a word of its recent messages finds it, below anything whose
 * own name matched and never as the top hit. The row shows only who it is with and
 * when it last moved: what was said stays in the messages app.
 */
internal class MessageThread(
    threadId: Long,
    private val address: String,
    name: String?,
    private val time: Long,
    /** The recent messages, newest first. */
    recent: List<String>,
) : SearchItem {
    override val id = "sms:$threadId"
    override val title = name ?: address
    override val detail get() = RelativeTime.ago(System.currentTimeMillis(), time)
    override val keys = listOfNotNull(title, address.takeIf { name != null })
        .map(::SearchKey).toTypedArray()
    override val mentions = recent.joinToString(" ").takeIf { it.isNotBlank() }?.let(::SearchKey)
    override val actions = listOf(
        ItemAction(OPEN, "Message", Icons.message) { context, source ->
            Launch.start(context, source, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", address, null)), TAG)
        },
    )

    private companion object {
        const val OPEN = "open"
        const val TAG = "min/messages"
    }
}
