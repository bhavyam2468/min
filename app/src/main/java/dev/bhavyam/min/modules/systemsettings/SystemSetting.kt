package dev.bhavyam.min.modules.systemsettings

import android.content.Intent
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * A page of the phone's own settings, found by its name or by the words people use for it. When
 * [fullPage] is given, [action] is a quick panel (Wi-Fi, volume…) and the second action opens
 * that full page. When the page has a [state] (battery, storage, Wi-Fi…), the row shows how the
 * phone is (its last [Reading]) instead of "Settings".
 */
internal class SystemSetting(
    action: String,
    title: String,
    words: List<String>,
    glyph: Icons.Icon = Icons.sliders,
    fullPage: String? = null,
    private val state: Reading? = null,
) : SearchItem {
    override val id = "setting:$action"
    override val title = title
    override val detail: String get() = state?.now() ?: SETTINGS
    override val isLive get() = state != null
    override val keys = (listOf(title, "Settings $title") + words).map(::SearchKey).toTypedArray()

    /** What opens the page (also how the module checks the phone has it). */
    val intent: Intent = Intent(action)

    override val actions = buildList {
        add(ItemAction(OPEN, "Open", glyph) { context, source -> Launch.start(context, source, Intent(intent), TAG) })
        if (fullPage != null) add(ItemAction(FULL_PAGE, "All settings", Icons.open) { context, source -> Launch.start(context, source, Intent(fullPage), TAG) })
    }

    private companion object {
        const val SETTINGS = "Settings"
        const val OPEN = "open"
        const val FULL_PAGE = "full"
        const val TAG = "min/settings"
    }
}
