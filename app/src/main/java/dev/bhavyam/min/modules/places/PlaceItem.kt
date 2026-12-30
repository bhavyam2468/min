package dev.bhavyam.min.modules.places

import android.content.Intent
import android.net.Uri
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * The way to a place, or the places of a kind nearby, in the map app: Google Maps' navigation when
 * it is installed, otherwise whatever app handles map links.
 */
internal class PlaceItem(request: PlaceRequest, hasGoogleMaps: Boolean) : SearchItem {
    override val id = "answer:place"
    override val title = when (request) {
        is PlaceRequest.Directions -> "Directions to ${request.place}"
        is PlaceRequest.Nearby -> "${request.place} near me"
    }
    override val detail = "Maps"
    override val keys = emptyArray<SearchKey>()
    override val actions = listOf(
        when (request) {
            is PlaceRequest.Directions -> ItemAction("directions", "Directions", Icons.directions) { context, source ->
                Launch.start(context, source, directions(request.place, hasGoogleMaps), TAG)
            }
            is PlaceRequest.Nearby -> ItemAction("nearby", "Show on map", Icons.pin) { context, source ->
                Launch.start(context, source, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(request.place)}")), TAG)
            }
        },
    )

    private fun directions(place: String, hasGoogleMaps: Boolean): Intent =
        if (hasGoogleMaps) Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${Uri.encode(place)}")).setPackage(GOOGLE_MAPS)
        else Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(place)}"))

    companion object {
        private const val TAG = "min/places"
        const val GOOGLE_MAPS = "com.google.android.apps.maps"
    }
}
