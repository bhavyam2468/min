package dev.bhavyam.min.ui.popup

import android.view.View
import dev.bhavyam.min.apps.AppEntry
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.SearchItem

/**
 * What holding a result, or a row of home, offers: on home or off it, a card on the widgets page or
 * not, in search pinned to it or hidden from it, share it (a file, a person, a link…), a name to find it by, and (for an app) its info page.
 */
class ItemMenu(private val host: Host) {

    interface Host {
        fun isOnHome(item: SearchItem): Boolean
        fun toggleHome(item: SearchItem)

        /** Whether there is a widgets page, and whether [item] is on it. */
        val hasWidgets: Boolean
        fun isOnWidgets(item: SearchItem): Boolean
        fun toggleWidgets(item: SearchItem)

        /** Whether [item] shows on the empty search. */
        fun isPinned(item: SearchItem): Boolean
        fun togglePin(item: SearchItem)

        /** Whether search only finds [item] by its whole name. */
        fun isHidden(item: SearchItem): Boolean
        fun toggleHidden(item: SearchItem)
        fun openAppInfo(app: AppEntry, source: View)
        fun share(item: SearchItem, source: View)

        /** Whether search can find [item] again (not an answer worked out from the query), so it can be kept somewhere or named. */
        fun canKeep(item: SearchItem): Boolean

        /** The name the user gave [item], if any. */
        fun nameOf(item: SearchItem): String?
        fun name(item: SearchItem)
        fun unname(item: SearchItem)
    }

    /** The menu's lines for [item], held [inSearch] or on home, top to bottom; empty when there is nothing to offer. */
    fun optionsFor(item: SearchItem, inSearch: Boolean): List<MenuOption> = buildList {
        val keep = host.canKeep(item)
        if (keep) {
            add(MenuOption(Icons.home, if (host.isOnHome(item)) "Remove from home" else "Add to home") { host.toggleHome(item) })
            if (host.hasWidgets) add(MenuOption(Icons.panes, if (host.isOnWidgets(item)) "Remove from widgets" else "Add to widgets") { host.toggleWidgets(item) })
            if (inSearch) add(MenuOption(Icons.pushPin, if (host.isPinned(item)) "Unpin from search" else "Pin to search") { host.togglePin(item) })
        }
        if (item.share != null) add(MenuOption(Icons.share, "Share") { host.share(item, it) })
        if (keep) {
            val name = host.nameOf(item)
            add(MenuOption(Icons.tag, if (name == null) "Name it" else "Rename “$name”") { host.name(item) })
            if (name != null) add(MenuOption(Icons.trash, "Remove name") { host.unname(item) })
        }
        if (keep && inSearch) add(MenuOption(Icons.hide, if (host.isHidden(item)) "Show in search" else "Hide from search") { host.toggleHidden(item) })
        if (item is AppEntry) add(MenuOption(Icons.info, "App info") { host.openAppInfo(item, it) })
    }
}
