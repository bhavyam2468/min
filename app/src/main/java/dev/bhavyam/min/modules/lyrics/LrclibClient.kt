package dev.bhavyam.min.modules.lyrics

import dev.bhavyam.min.core.Http
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Fetches synced or plain lyrics from LRCLIB. Queries exact track/artist/duration first, falls
 * back to search (picking the closest duration match with synced lyrics when available), and
 * retries with common title/artist noise stripped if the raw query misses.
 */
internal class LrclibClient(
    private val httpGet: (String) -> String? = Http::get,
) {

    sealed interface FetchResult {
        data class Synced(val lrc: String) : FetchResult
        data class Plain(val text: String) : FetchResult
        data object NotFound : FetchResult
        data object Failed : FetchResult
        data object Cancelled : FetchResult
    }

    fun fetch(
        title: String,
        artist: String,
        durationMs: Long,
        cancelled: () -> Boolean = { false },
    ): FetchResult {
        val rawTitle = title.trim()
        val rawArtist = artist.trim()
        if (rawTitle.isEmpty()) return FetchResult.NotFound
        val durationSec = if (durationMs > 0L) ((durationMs + 500L) / 1000L).toInt() else 0

        var sawSuccess = false
        var plainFallback: String? = null

        val rawAttempt = lookup(rawTitle, rawArtist, durationSec, cancelled)
        when (rawAttempt) {
            is Attempt.Cancelled -> return FetchResult.Cancelled
            is Attempt.Synced -> return FetchResult.Synced(rawAttempt.lrc)
            is Attempt.Instrumental -> return FetchResult.NotFound
            is Attempt.Plain -> {
                sawSuccess = true
                plainFallback = rawAttempt.text
            }
            is Attempt.Miss -> if (rawAttempt.sawSuccess) sawSuccess = true
        }

        val cleanedTitle = cleanTitle(rawTitle)
        val cleanedArtist = cleanArtist(rawArtist)
        if (cleanedTitle != rawTitle || cleanedArtist != rawArtist) {
            when (val cleanedAttempt = lookup(cleanedTitle, cleanedArtist, durationSec, cancelled)) {
                is Attempt.Cancelled -> return FetchResult.Cancelled
                is Attempt.Synced -> return FetchResult.Synced(cleanedAttempt.lrc)
                is Attempt.Instrumental -> if (plainFallback == null) return FetchResult.NotFound
                is Attempt.Plain -> {
                    sawSuccess = true
                    if (plainFallback == null) plainFallback = cleanedAttempt.text
                }
                is Attempt.Miss -> if (cleanedAttempt.sawSuccess) sawSuccess = true
            }
        }

        if (plainFallback != null) return FetchResult.Plain(plainFallback)
        return if (sawSuccess) FetchResult.NotFound else FetchResult.Failed
    }

    private sealed interface Attempt {
        data class Synced(val lrc: String) : Attempt
        data class Plain(val text: String) : Attempt
        data object Instrumental : Attempt
        data class Miss(val sawSuccess: Boolean) : Attempt
        data object Cancelled : Attempt
    }

    private fun lookup(
        title: String,
        artist: String,
        durationSec: Int,
        cancelled: () -> Boolean,
    ): Attempt {
        var sawSuccess = false
        var plainFallback: String? = null

        if (artist.isNotEmpty()) {
            if (cancelled()) return Attempt.Cancelled
            val getRaw = httpGet(getUrl(title, artist, durationSec))
            if (getRaw != null) {
                sawSuccess = true
                parseTrack(getRaw)?.let { track ->
                    if (track.synced != null) return Attempt.Synced(track.synced)
                    if (track.plain != null) plainFallback = track.plain
                    else if (track.instrumental) return Attempt.Instrumental
                }
            }
        }

        if (cancelled()) return Attempt.Cancelled
        val query = if (artist.isNotEmpty()) "$artist $title" else title
        val searchRaw = httpGet(searchUrl(query))
        if (searchRaw != null) {
            sawSuccess = true
            val best = pickBest(parseSearch(searchRaw), durationSec)
            if (best?.synced != null) return Attempt.Synced(best.synced)
            if (plainFallback == null && best?.plain != null) plainFallback = best.plain
        }

        return if (plainFallback != null) Attempt.Plain(plainFallback) else Attempt.Miss(sawSuccess)
    }

    private class Candidate(
        val synced: String?,
        val plain: String?,
        val durationSec: Double,
        val instrumental: Boolean,
    )

    private fun parseTrack(raw: String): Candidate? = try {
        toCandidate(JSONObject(raw))
    } catch (_: JSONException) {
        null
    }

    private fun parseSearch(raw: String): List<Candidate> = try {
        val array = JSONArray(raw)
        ArrayList<Candidate>(array.length()).apply {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                add(toCandidate(obj))
            }
        }
    } catch (_: JSONException) {
        emptyList()
    }

    private fun toCandidate(obj: JSONObject): Candidate {
        val rawSynced = obj.stringOrNull("syncedLyrics")
        val synced = rawSynced?.takeIf { LrcParser.parse(it).isNotEmpty() }
        val rawPlain = obj.stringOrNull("plainLyrics")
        val plain = rawPlain?.takeIf { LrcParser.parsePlain(it).isNotEmpty() }
        return Candidate(
            synced = synced,
            plain = plain,
            durationSec = obj.optDouble("duration", -1.0),
            instrumental = obj.optBoolean("instrumental", false),
        )
    }

    private fun pickBest(candidates: List<Candidate>, targetSec: Int): Candidate? {
        val usable = candidates.filter { it.synced != null || it.plain != null }
        if (usable.isEmpty()) return null
        if (targetSec <= 0) {
            return usable.firstOrNull { it.synced != null } ?: usable.first()
        }
        fun diff(c: Candidate) = if (c.durationSec > 0.0) abs(c.durationSec - targetSec) else Double.MAX_VALUE
        val closeSynced = usable.filter { it.synced != null && diff(it) <= CLOSE_DURATION_SEC }.minByOrNull(::diff)
        if (closeSynced != null) return closeSynced
        val closePlain = usable.filter { it.plain != null && diff(it) <= CLOSE_DURATION_SEC }.minByOrNull(::diff)
        if (closePlain != null) return closePlain
        val anySynced = usable.filter { it.synced != null }.minByOrNull(::diff)
        if (anySynced != null) return anySynced
        return usable.minByOrNull(::diff)
    }

    private fun getUrl(title: String, artist: String, durationSec: Int): String = buildString {
        append(API_GET)
        append("?track_name=").append(encode(title))
        append("&artist_name=").append(encode(artist))
        if (durationSec > 0) append("&duration=").append(durationSec)
    }

    private fun searchUrl(query: String): String = "$API_SEARCH?q=${encode(query)}"

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun JSONObject.stringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    companion object {
        private const val API_GET = "https://lrclib.net/api/get"
        private const val API_SEARCH = "https://lrclib.net/api/search"
        private const val CLOSE_DURATION_SEC = 15.0

        private val PAREN_NOISE = Regex(
            """\s*[\(\[](?:[^)\]]*\b(?:remaster(?:ed)?|feat\.?|ft\.?|featuring|with|deluxe|bonus|radio\s+edit|single\s+version|album\s+version|explicit|clean|live|acoustic|anniversary|mono|stereo|original|official|lyric\s+video|audio|from\s+["'“].*|soundtrack|mix|edit|version)\b[^)\]]*|\d{4}\s*remaster(?:ed)?)[\)\]]""",
            RegexOption.IGNORE_CASE,
        )
        private val DASH_NOISE = Regex(
            """\s+[-–—]\s+(?:(?:\d{4}\s+)?remaster(?:ed)?(?:\s+\d{4})?|single\s+version|album\s+version|radio\s+edit|bonus\s+track|live.*|acoustic.*|deluxe.*|explicit|clean|.*(?:mix|edit|version))\s*$""",
            RegexOption.IGNORE_CASE,
        )
        private val FEAT_SUFFIX = Regex(
            """\s+(?:feat\.?|ft\.?|featuring)\s+.*$""",
            RegexOption.IGNORE_CASE,
        )
        private val WHITESPACE = Regex("""\s+""")

        /** Strips remaster/feat/edition suffixes as a fallback when an exact title misses. */
        fun cleanTitle(title: String): String {
            val trimmed = title.trim()
            if (trimmed.isEmpty()) return trimmed
            val cleaned = trimmed
                .replace(PAREN_NOISE, "")
                .replace(DASH_NOISE, "")
                .replace(FEAT_SUFFIX, "")
                .replace(WHITESPACE, " ")
                .trim()
            return cleaned.ifEmpty { trimmed }
        }

        /** Strips featured-artist suffixes while keeping artist names like "Tyler, The Creator". */
        fun cleanArtist(artist: String): String {
            val trimmed = artist.trim()
            if (trimmed.isEmpty()) return trimmed
            val cleaned = trimmed
                .replace(PAREN_NOISE, "")
                .replace(FEAT_SUFFIX, "")
                .replace(WHITESPACE, " ")
                .trim()
            return cleaned.ifEmpty { trimmed }
        }
    }
}
