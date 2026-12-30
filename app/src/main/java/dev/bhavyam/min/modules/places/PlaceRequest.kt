package dev.bhavyam.min.modules.places

/**
 * What a query asks of a map: the way to a place ("directions to X", "navigate to X", "how to get
 * to X"), or the places of a kind around the user ("pizza near me"). [text] is as typed, so the
 * place keeps its capitals.
 */
internal sealed interface PlaceRequest {
    val place: String

    class Directions(override val place: String) : PlaceRequest

    class Nearby(override val place: String) : PlaceRequest

    companion object {
        fun parse(text: String): PlaceRequest? {
            for (prefix in DIRECTIONS) {
                if (text.startsWith(prefix, ignoreCase = true)) return named(text.substring(prefix.length), ::Directions)
            }
            if (text.endsWith(NEAR_ME, ignoreCase = true)) return named(text.substring(0, text.length - NEAR_ME.length), ::Nearby)
            return null
        }

        private fun named(place: String, build: (String) -> PlaceRequest): PlaceRequest? =
            place.trim().takeIf { it.length >= MIN_PLACE }?.let(build)

        private const val MIN_PLACE = 2
        private const val NEAR_ME = " near me"
        private val DIRECTIONS = listOf(
            "directions to ", "get directions to ", "navigate to ", "route to ", "take me to ",
            "how to get to ", "how do i get to ", "how to reach ",
        )
    }
}
