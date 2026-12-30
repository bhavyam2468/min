package dev.bhavyam.min.modules.spotify

import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.CatalogProvider
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchEngine
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import dev.bhavyam.min.search.SearchProvider
import dev.bhavyam.min.search.Usage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyRankerTest {

    private fun hit(
        kind: SpotifyKind,
        id: String,
        title: String,
        sub: String = kind.label,
        rank: Int = 0,
        pop: Int = SpotifySearchHit.UNKNOWN_POPULARITY,
        album: String = "",
    ) = SpotifySearchHit(SpotifyEntry("spotify:${kind.path}:$id", kind, title, sub), rank, pop, album)

    @Test fun spotifyRankBeatsShorterTitleEvenWithoutPopularity() {
        val ranked = SpotifyRanker.rank(
            "hello",
            listOf(
                hit(SpotifyKind.Track, "3", "Hello", "Nobody", rank = 3),
                hit(SpotifyKind.Track, "2", "Hello", "Cover", rank = 1),
                hit(SpotifyKind.Track, "1", "Hello (Remastered)", "Adele", rank = 0),
            ),
        )
        assertEquals(listOf("spotify:track:1", "spotify:track:2", "spotify:track:3"), ranked.map { it.entry.uri })
    }

    @Test fun popularityBreaksCrossTypeTies() {
        assertEquals(
            "spotify:track:adele",
            SpotifyRanker.rank("hello", listOf(hit(SpotifyKind.Artist, "a", "Hello", pop = 15), hit(SpotifyKind.Track, "adele", "Hello", "Adele", pop = 82))).first().entry.uri,
        )
        assertEquals(
            "spotify:artist:queen",
            SpotifyRanker.rank("queen", listOf(hit(SpotifyKind.Track, "t", "Queen", "Indie", pop = 30), hit(SpotifyKind.Artist, "queen", "Queen", pop = 89))).first().entry.uri,
        )
    }

    @Test fun artistQueryAndSongArtistBothOrdersAndApostrophes() {
        val drake = SpotifyRanker.rank(
            "drake",
            listOf(
                hit(SpotifyKind.Track, "low", "Wu", "Drake", rank = 4, pop = 55),
                hit(SpotifyKind.Track, "top", "One Dance", "Drake", rank = 0, pop = 88),
                hit(SpotifyKind.Artist, "drake", "Drake", rank = 0, pop = 95),
            ),
        )
        assertEquals(listOf("spotify:artist:drake", "spotify:track:top", "spotify:track:low"), drake.map { it.entry.uri })

        val weekndHits = listOf(
            hit(SpotifyKind.Artist, "w", "The Weeknd", pop = 95),
            hit(SpotifyKind.Track, "bl", "Blinding Lights", "The Weeknd", pop = 90),
        )
        assertEquals("spotify:track:bl", SpotifyRanker.rank("blinding lights weeknd", weekndHits).first().entry.uri)
        assertEquals("spotify:track:bl", SpotifyRanker.rank("weeknd blinding lights", weekndHits).first().entry.uri)

        val godsPlan = SpotifyRanker.rank("gods plan", listOf(hit(SpotifyKind.Track, "r", "Gods Plan Remix", "DJ", rank = 1), hit(SpotifyKind.Track, "g", "God's Plan", "Drake", rank = 0)))
        assertEquals("spotify:track:g", godsPlan.first().entry.uri)
    }

    @Test fun semanticHitsKeepTierThreeAndSearchEngineKeepsLocalPriority() {
        val semantic = SpotifyRanker.rank("bohemain rapsody", listOf(hit(SpotifyKind.Artist, "q", "Queen"), hit(SpotifyKind.Track, "br", "Bohemian Rhapsody", "Queen")))
        assertEquals("spotify:track:br", semantic.first().entry.uri)
        assertTrue(semantic.all { FuzzyMatcher.tier(it.score) == 3 })

        val maps = item("app:maps", "Google Maps")
        val chatGpt = item("app:chatgpt", "ChatGPT")
        val apps = object : CatalogProvider() {
            override val category = Category("apps", "Apps")
            override val isAvailable = true
            override val catalog = listOf(maps, chatGpt)
        }
        val live = mapOf(
            "blinding lights" to listOf(hit(SpotifyKind.Track, "cover", "Blinding Lights", "Cover", rank = 2, pop = 20), hit(SpotifyKind.Track, "orig", "Blinding Lights (Album)", "The Weeknd", rank = 0, pop = 92)),
            "maps" to listOf(hit(SpotifyKind.Track, "m", "Maps", "Maroon 5", pop = 85)),
            "chastgpt" to listOf(hit(SpotifyKind.Track, "x", "ChatGPT", "Nobody")),
        )
        val spotify = object : SearchProvider {
            override val category = Category("spotify", "Spotify")
            override val isAvailable = true
            override fun query(query: Query, out: Hits) {
                for (h in SpotifyRanker.rank(query.normalized, live[query.normalized].orEmpty(), phoneBest = out.best)) out.add(item(h.entry.uri, h.entry.title), h.score)
            }
        }
        val engine = SearchEngine(listOf(apps, spotify), Usage(object : Usage.Store { override fun load(into: Usage) = Unit; override fun save(from: Usage) = Unit }))

        engine.search("maps")
        assertEquals(maps, engine.top)
        engine.search("chastgpt")
        assertEquals(chatGpt, engine.top)
        engine.search("blinding lights")
        assertEquals("spotify:track:orig", engine.top?.id)
    }

    @Test fun aLikedSongDoesNotBuryTheArtistTyped() {
        val artist = hit(SpotifyKind.Artist, "d", "Drake")
        val liked = hit(SpotifyKind.Track, "o", "One Dance", "Drake")
        // "Drake One Dance" is one of the song's other names, which count as tier 4 at best.
        val songScore = SpotifyRanker.inLibrary("drake", liked, 4 * FuzzyMatcher.TIER - 15)
        assertTrue(SpotifyRanker.rank("drake", listOf(artist), libraryTier = 4).first().score > songScore)

        val gracie = hit(SpotifyKind.Artist, "g", "Gracie Abrams")
        val unlearn = hit(SpotifyKind.Track, "u", "Unlearn (with Gracie Abrams)", "benny blanco")
        val matched = FuzzyMatcher.score("gracie", SearchKey(unlearn.entry.title))
        assertTrue(SpotifyRanker.rank("gracie", listOf(gracie), FuzzyMatcher.tier(matched)).first().score > SpotifyRanker.inLibrary("gracie", unlearn, matched))
    }

    @Test fun aLibraryNameTypedInFullKeepsItsScore() {
        val matched = FuzzyMatcher.score("hello", SearchKey("Hello"))
        assertEquals(matched, SpotifyRanker.inLibrary("hello", hit(SpotifyKind.Track, "h", "Hello", "Adele"), matched))
    }

    @Test fun aTypoOrHalfAMatchIsAWeakMatch() {
        fun tierOf(query: String, title: String) = FuzzyMatcher.tier(SpotifyRanker.rank(query, listOf(hit(SpotifyKind.Track, "t", title, "Someone"))).first().score)
        assertEquals(3, tierOf("chastgpt", "ChatGPT"))
        assertEquals(3, tierOf("google mapz", "Google Me"))
        assertEquals(4, tierOf("google me", "Google Me"))
    }

    private fun item(id: String, title: String) = object : SearchItem {
        override val id = id
        override val title = title
        override val keys = arrayOf(SearchKey(title))
        override val actions = listOf(ItemAction("play", "Play", Icons.play) { _, _ -> })
    }
}
