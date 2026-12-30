package dev.bhavyam.min.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction

/**
 * What a result hands to another app when shared: a text, or a file behind a temporary read grant.
 * The system's share sheet picks where it goes.
 */
fun interface Share {
    fun intent(context: Context): Intent

    /** Opens the share sheet for it, growing out of [source]. */
    fun send(context: Context, source: View?) =
        Launch.start(context, source, Intent.createChooser(intent(context), null), TAG)

    /** The "Share" way of a result that shares itself. */
    fun action() = ItemAction(ID, LABEL, Icons.share) { context, source -> send(context, source) }

    companion object {
        /** [text] (read when it is shared, so an item can be rewritten in place). */
        fun text(text: () -> String) = Share { Intent(Intent.ACTION_SEND).setType(TEXT).putExtra(Intent.EXTRA_TEXT, text()) }

        /** The thing at [uri], of type [mime], readable by whichever app it goes to. */
        fun content(mime: String, uri: (Context) -> Uri) = Share { context ->
            Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri(context)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        const val ID = "share"
        private const val LABEL = "Share"
        private const val TEXT = "text/plain"
        private const val TAG = "min/share"
    }
}
