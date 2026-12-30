package dev.bhavyam.min.modules.spotify

import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.search.SearchKey
import java.util.Locale

internal data class SpotifySearchHit(
    val entry: SpotifyEntry,
    val rank: Int,
    val popularity: Int = UNKNOWN_POPULARITY,
    val album: String = "",
) {
    companion object {
        const val UNKNOWN_POPULARITY = -1
    }
}

internal class RankedSpotifyHit(val entry: SpotifyEntry, val score: Int)

/**
 * Ranks live Spotify search hits by Spotify's own per-type [SpotifySearchHit.rank] and optional
 * [SpotifySearchHit.popularity] plus query-match quality, instead of shortest-title ties.
 * A hit with every typed word in its title, artist or album sits in tier 4, below what the phone itself
 * matches by name; one with only some of them, or a typo, sits in tier 3, or under the phone's own
 * 1-typo matches when it has any, so it never drops or outranks those. Library items are scored on the same scale ([inLibrary]), so a liked
 * song doesn't bury the artist who was typed.
 */
internal object SpotifyRanker {

    /**
     * [libraryTier] is the best tier the library matched at (0: none): a hit whose title starts with
     * the query is as good a name match as those, and is ranked among them. [phoneBest] is the best
     * score of the sources before this one ([dev.bhavyam.min.search.Hits.best]).
     */
    fun rank(query: String, hits: List<SpotifySearchHit>, libraryTier: Int = 0, phoneBest: Int = FuzzyMatcher.NO_MATCH): List<RankedSpotifyHit> {
        if (hits.isEmpty()) return emptyList()
        val qWords = words(query)
        val qNorm = qWords.joinToString(" ")
        val fuzzyQuery = FuzzyMatcher.normalize(query)
        val weakTier = if (FuzzyMatcher.tier(phoneBest) in TYPO_TIERS) TYPO_TIERS.first else SEMANTIC_TIER

        return hits
            .map { hit -> hit to scoreOf(qNorm, qWords, fuzzyQuery, hit, libraryTier, weakTier) }
            .sortedWith(compareByDescending<Pair<SpotifySearchHit, Int>> { it.second }.thenBy { it.first.rank })
            .map { (hit, score) -> RankedSpotifyHit(hit.entry, score) }
    }

    /**
     * The score of a library item that [matched] offline, once Spotify has answered too: the same tier,
     * placed in it like an online hit. A name typed in full, and a weak match, stay as they were.
     */
    fun inLibrary(query: String, hit: SpotifySearchHit, matched: Int): Int {
        val tier = FuzzyMatcher.tier(matched)
        if (tier < MATCH_TIER || FuzzyMatcher.isWhole(matched, query.length)) return matched
        val qWords = words(query)
        return scoreIn(tier, matchBonus(qWords.joinToString(" "), qWords, query, hit), hit)
    }

    private fun scoreOf(qNorm: String, qWords: List<String>, fuzzyQuery: String, hit: SpotifySearchHit, libraryTier: Int, weakTier: Int): Int {
        val match = matchBonus(qNorm, qWords, fuzzyQuery, hit)
        val tier = when {
            match < ALL_WORDS -> weakTier
            words(hit.entry.title).joinToString(" ").startsWith(qNorm) -> maxOf(MATCH_TIER, libraryTier)
            else -> MATCH_TIER
        }
        return scoreIn(tier, match, hit)
    }

    private fun scoreIn(tier: Int, match: Int, hit: SpotifySearchHit): Int {
        val pop = if (hit.popularity >= 0) hit.popularity.coerceIn(0, 100) - 50 else 0
        val kind = when (hit.entry.kind) {
            SpotifyKind.Track -> 35
            SpotifyKind.Artist -> 25
            SpotifyKind.Album -> 15
            SpotifyKind.Playlist -> 0
        }
        val within = (match + kind - hit.rank * RANK_STEP + pop + WITHIN_OFFSET).coerceIn(0, MAX_ONLINE_WITHIN)
        return (tier - 1) * FuzzyMatcher.TIER + 1 + within
    }

    private fun matchBonus(qNorm: String, qWords: List<String>, fuzzyQuery: String, hit: SpotifySearchHit): Int {
        if (qWords.isEmpty()) return 0
        val titleWords = words(hit.entry.title)
        val titleNorm = titleWords.joinToString(" ")
        if (titleNorm == qNorm) return 180
        if (titleNorm.startsWith(qNorm)) return 150

        val metaWords = if (hit.entry.kind == SpotifyKind.Track || hit.entry.kind == SpotifyKind.Album) {
            words("${hit.entry.subtitle.takeUnless { it == hit.entry.kind.label }.orEmpty()} ${hit.album}")
        } else {
            emptyList()
        }
        val inTitle = qWords.count { w -> titleWords.any { it.startsWith(w) } }
        val covered = qWords.count { w -> titleWords.any { it.startsWith(w) } || metaWords.any { it.startsWith(w) } }
        return when {
            inTitle == qWords.size -> 130
            covered == qWords.size && inTitle > 0 -> 175
            covered == qWords.size -> ALL_WORDS
            covered > 0 -> 45 + covered * 40 / qWords.size // always under ALL_WORDS
            fuzzyQuery.isNotEmpty() && FuzzyMatcher.score(fuzzyQuery, SearchKey(hit.entry.title)) != FuzzyMatcher.NO_MATCH -> 40
            else -> 0
        }
    }

    private fun words(raw: String): List<String> =
        raw.lowercase(Locale.ROOT).replace("'", "").replace("\u2019", "").split(NON_ALNUM).filter(String::isNotEmpty)

    private val NON_ALNUM = Regex("[^\\p{L}\\p{N}]+")

    /** The least a hit gets for having every typed word somewhere. */
    private const val ALL_WORDS = 95
    private const val MATCH_TIER = 4
    private const val SEMANTIC_TIER = 3
    private val TYPO_TIERS = 1..2
    private const val RANK_STEP = 55
    private const val WITHIN_OFFSET = 550
    private const val MAX_ONLINE_WITHIN = 900
}
