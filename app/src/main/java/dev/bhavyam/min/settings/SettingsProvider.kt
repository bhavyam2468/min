package dev.bhavyam.min.settings

import dev.bhavyam.min.MinApp
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.CatalogProvider
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * min's own settings in search: type "feel" or "status bar" and land on that row; "customise"
 * opens the editor itself. Built from the same registry as the settings screen, so it never drifts.
 */
class SettingsProvider(sections: List<Section>, private val settings: SettingsStore) : CatalogProvider() {

    private class Entry(val setting: SettingItem, section: String) : SearchItem {
        override val id = "min:${setting.key}"
        override val title = setting.title
        override val detail = section
        override val keys = arrayOf(SearchKey(setting.title), SearchKey("min ${setting.title}"))
        override val actions = listOf(ItemAction(OPEN, "Open", Icons.sliders, opens = false) { context, _ -> MinApp.of(context).ui?.showSetting(setting) })
    }

    override val category = Category("min", "min")
    override val isAvailable get() = settings[SettingsRegistry.SEARCH_MIN]
    override val catalog: List<SearchItem> = sections.flatMap { section ->
        section.groups.flatMap { it.items }.filter { it.title.isNotBlank() }.map { Entry(it, section.title) }
    }

    private companion object {
        const val OPEN = "open"
    }
}
