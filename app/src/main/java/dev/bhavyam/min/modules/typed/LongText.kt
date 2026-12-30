package dev.bhavyam.min.modules.typed

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import dev.bhavyam.min.core.CopyAction
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.core.Share
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import dev.bhavyam.min.tasks.Tasks

/**
 * Something written or pasted rather than searched for — several lines, or a long run of words:
 * keep it as a note in the phone's notes app, as tasks (a line each), or share it.
 */
internal class LongText(context: Context, private val tasks: Tasks) : SearchItem {
    override val id = "typed:text"
    override var title = ""
        private set
    override val detail get() = if (tasks.has(text)) "In your tasks" else "Text"
    override val keys = emptyArray<SearchKey>()

    private var text = ""
    private val notes = notesApp(context.packageManager)

    override val share = Share.text { text }

    override val actions = listOfNotNull(
        notes?.let { app ->
            ItemAction("note", "Save as note", Icons.note) { context, source ->
                Launch.start(context, source, send().setPackage(app), TAG)
            }
        },
        ItemAction("task", "Save as task", Icons.task, opens = false) { _, _ -> tasks.add(text) },
        share.action(),
        CopyAction.of { text },
    )

    /** Whether [typed] reads as text to keep rather than a search; if so, this item now shows it. */
    fun read(typed: String): Boolean {
        if (!Query.isWriting(typed)) return false
        text = typed
        title = typed.lineSequence().first().take(TITLE_CHARS)
        return true
    }

    private fun send() = Intent(Intent.ACTION_SEND).setType(PLAIN).putExtra(Intent.EXTRA_TEXT, text)

    private companion object {
        const val TITLE_CHARS = 48
        const val PLAIN = "text/plain"
        const val TAG = "min/text"

        /** Notes apps people keep text in, tried after the phone's own notes app. */
        val NOTES = listOf("com.samsung.android.app.notes", "com.google.android.keep", "com.microsoft.office.onenote")

        /** The app that keeps notes here and takes shared text: the phone's notes app if it has one, else a known one. */
        fun notesApp(pm: PackageManager): String? {
            val takesText = { pkg: String -> pm.resolveActivity(Intent(Intent.ACTION_SEND).setType(PLAIN).setPackage(pkg), 0) != null }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                pm.resolveActivity(Intent(Intent.ACTION_CREATE_NOTE), 0)?.activityInfo?.packageName?.takeIf(takesText)?.let { return it }
            }
            return NOTES.firstOrNull(takesText)
        }
    }
}
