package dev.bhavyam.min.modules.places

import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchProvider
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Toggle

/** "directions to the airport", "pizza near me": hands the place to the map app, with no command to type. */
object PlacesModule : Module {
    override val id = "places"
    override val order = 66

    private val ENABLED = Toggle(id, "Places and directions", "Coffee near me", true)

    override fun install(host: ModuleHost) {
        var hasGoogleMaps = false
        host.onAppsChanged {
            hasGoogleMaps = host.context.packageManager.getLaunchIntentForPackage(PlaceItem.GOOGLE_MAPS) != null
        }
        host.searchProvider(object : SearchProvider {
            override val category = Category("places", "Maps")
            override val isAvailable get() = host.settings[ENABLED]

            override fun query(query: Query, out: Hits) {
                val request = PlaceRequest.parse(query.text) ?: return
                out.add(PlaceItem(request, hasGoogleMaps), Hits.ANSWER)
            }
        })
        host.settingsSection(SourcePage.Answers, Group(null, listOf(ENABLED)))
    }
}
