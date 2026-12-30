package dev.bhavyam.min.modules.websearch

import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.settings.Custom
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.SourcePage

/** "Search … on the web, YouTube, Spotify…" offers, and their reorderable list in settings. */
object WebSearchModule : Module {
    override val id = "websearch"
    override val order = 900

    override fun install(host: ModuleHost) {
        val targets = SearchTargets(host.context.packageManager, host.prefs)
        host.searchProvider(FallbackProvider(targets))
        host.onAppsChanged(targets::refresh)
        val list = Custom("providers", "", null, { targets.installed.map { it.name } }) { context, settings ->
            ProviderListView(context, targets, settings)
        }
        host.settingsSection(SourcePage.Web, Group("Beside the search bar", listOf(list)))
    }
}
