package dev.bhavyam.min.apps

import android.content.ComponentName
import android.os.UserHandle
import dev.bhavyam.min.MinApp
import dev.bhavyam.min.core.Thumbnail
import dev.bhavyam.min.icons.AppPicture
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import dev.bhavyam.min.search.Usage

/** A launchable activity. [key] is stable across reloads; [id] (built from it) is what search and home store. */
class AppEntry(
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val key: String,
) : SearchItem {
    override val id = Usage.APP_PREFIX + key
    override val title get() = label
    override val keys = arrayOf(SearchKey(label))
    override val thumbnail = Thumbnail { context, size -> MinApp.of(context).apps.icon(this)?.let { AppPicture.of(it, size) } }
    override val actions = listOf(ItemAction(OPEN, "Open", Icons.open) { context, source -> MinApp.of(context).apps.launch(this, source) })

    private companion object {
        const val OPEN = "open"
    }
}
