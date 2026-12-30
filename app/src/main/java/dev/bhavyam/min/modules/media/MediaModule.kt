package dev.bhavyam.min.modules.media

import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchProvider
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Toggle

/**
 * "play despacito": plays it in the music app, with no command to type beyond the word people
 * would say. Offered only while a music app is installed, and not over an app the phone already
 * matches well ("play store").
 */
object MediaModule : Module {
    override val id = "media"
    override val order = 65

    private val ENABLED = Toggle(id, "Play from search", "Type “play” and a song or artist", true)

    override fun install(host: ModuleHost) {
        var players: List<Player> = emptyList()
        host.onAppsChanged {
            host.background.execute {
                val found = Players.installed(host.context.packageManager)
                host.main.post {
                    players = found
                    host.refreshSearch()
                }
            }
        }
        host.searchProvider(object : SearchProvider {
            override val category = Category("play", "Play")
            override val isAvailable get() = host.settings[ENABLED]

            override fun query(query: Query, out: Hits) {
                val backend = host.player?.takeIf { it.isConnected }
                if ((players.isEmpty() && backend == null) || FuzzyMatcher.tier(out.best) >= STRONG_TIER) return
                val subject = PlayItem.subjectOf(query.text) ?: return
                out.add(PlayItem(subject, players, backend), Hits.ANSWER)
            }
        })
        host.settingsSection(SourcePage.Music, Group(null, listOf(ENABLED)))
    }

    /** At or above this tier (words in order) the phone already has a good match, which is what was meant. */
    private const val STRONG_TIER = 4
}
