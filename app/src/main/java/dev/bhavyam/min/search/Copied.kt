package dev.bhavyam.min.search

import android.content.ClipDescription
import android.content.ClipboardManager
import android.view.textclassifier.TextClassifier

/**
 * What was just copied, by the clipboard's own label only: reading the text itself is kept for when it
 * is pasted, as Android tells the user each time an app does.
 */
class Copied(val kind: Kind, val at: Long) {

    enum class Kind(val words: String) {
        Link("Paste link"), Email("Paste email"), Phone("Paste number"), Address("Paste address"), Text("Paste text")
    }

    companion object {
        /** Copied longer ago than this (ms), it is no longer what the user has in mind. */
        internal const val RECENT_MS = 2 * 60 * 1000L

        /** As sure as Android has to be of what the text is. */
        private const val SURE = 0.6f
        private const val SENSITIVE = "android.content.extra.IS_SENSITIVE"

        private val KINDS = listOf(
            TextClassifier.TYPE_URL to Kind.Link, TextClassifier.TYPE_EMAIL to Kind.Email,
            TextClassifier.TYPE_PHONE to Kind.Phone, TextClassifier.TYPE_ADDRESS to Kind.Address,
        )

        /** What [clipboard] holds, if it is text copied a moment ago and no secret (a password manager's, a code). */
        fun recent(clipboard: ClipboardManager, now: Long = System.currentTimeMillis()): Copied? = try {
            clipboard.primaryClipDescription?.takeIf {
                it.hasMimeType("text/*") && isRecent(it.timestamp, now) && it.extras?.getBoolean(SENSITIVE) != true
            }?.let { Copied(kindOf(it), it.timestamp) }
        } catch (_: RuntimeException) { // some phones' clipboards refuse
            null
        }

        internal fun isRecent(at: Long, now: Long) = now - at in 0..RECENT_MS

        private fun kindOf(what: ClipDescription): Kind {
            if (what.classificationStatus != ClipDescription.CLASSIFICATION_COMPLETE) return Kind.Text
            return KINDS.maxBy { what.getConfidenceScore(it.first) }.takeIf { what.getConfidenceScore(it.first) >= SURE }?.second ?: Kind.Text
        }
    }
}
