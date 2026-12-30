package dev.bhavyam.min.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction

/**
 * The "Copy" action of an answer: puts [text] (read when it runs, so an item can be rewritten in
 * place) on the clipboard. An item that can be copied several ways gives each its own [id] and [label].
 */
object CopyAction {
    fun of(id: String = "copy", label: String = "Copy", text: () -> String) = ItemAction(id, label, Icons.copy, opens = false) { context, _ ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        text().let { clipboard.setPrimaryClip(ClipData.newPlainText(it, it)) }
    }
}
