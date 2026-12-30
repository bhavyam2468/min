package dev.bhavyam.min.ui.home

import android.content.SharedPreferences
import dev.bhavyam.min.theme.Anchor
import org.json.JSONException
import org.json.JSONObject

/**
 * Dedicated saved grid anchors for Music Mode (portrait and landscape), kept completely separate
 * from regular home anchors so toggling Music Mode never disturbs the user's normal layout.
 */
class MusicAnchors internal constructor(
    initial: State,
    private val write: (State) -> Unit,
) {
    constructor(prefs: SharedPreferences) : this(
        initial = load(prefs),
        write = { prefs.edit().putString(KEY_MUSIC_ANCHORS, it.toJson().toString()).apply() },
    )

    /** Immutable snapshot of every Music Mode block's portrait and landscape anchors. */
    data class State(
        val clock: Anchor = DEFAULT_CLOCK,
        val clockWide: Anchor = DEFAULT_CLOCK_WIDE,
        val lyrics: Anchor = DEFAULT_LYRICS,
        val lyricsWide: Anchor = DEFAULT_LYRICS_WIDE,
        val nowPlaying: Anchor = DEFAULT_NOW_PLAYING,
        val nowPlayingWide: Anchor = DEFAULT_NOW_PLAYING_WIDE,
        val groups: Map<Int, Anchor> = emptyMap(),
        val groupsWide: Map<Int, Anchor> = emptyMap(),
    ) {
        fun groupAt(group: Int, wide: Boolean): Anchor =
            (if (wide) groupsWide[group] else groups[group])
                ?: if (wide) DEFAULT_GROUP_WIDE else DEFAULT_GROUP

        fun at(block: Block, wide: Boolean): Anchor = when {
            block.isClock -> if (wide) clockWide else clock
            block.isLyrics -> if (wide) lyricsWide else lyrics
            block.isNowPlaying -> if (wide) nowPlayingWide else nowPlaying
            else -> groupAt(block.group, wide)
        }

        fun moved(block: Block, wide: Boolean, anchor: Anchor): State = when {
            block.isClock -> if (wide) copy(clockWide = anchor) else copy(clock = anchor)
            block.isLyrics -> if (wide) copy(lyricsWide = anchor) else copy(lyrics = anchor)
            block.isNowPlaying -> if (wide) copy(nowPlayingWide = anchor) else copy(nowPlaying = anchor)
            else -> if (wide) copy(groupsWide = groupsWide + (block.group to anchor))
            else copy(groups = groups + (block.group to anchor))
        }

        fun toJson(): JSONObject = JSONObject()
            .put("clock", clock.encode())
            .put("clockWide", clockWide.encode())
            .put("lyrics", lyrics.encode())
            .put("lyricsWide", lyricsWide.encode())
            .put("nowPlaying", nowPlaying.encode())
            .put("nowPlayingWide", nowPlayingWide.encode())
            .put("groups", encodeMap(groups))
            .put("groupsWide", encodeMap(groupsWide))
            .put(DOCKS, true)
    }

    var state: State = initial
        private set

    fun at(block: Block, wide: Boolean): Anchor = state.at(block, wide)

    fun groupAt(group: Int, wide: Boolean): Anchor = state.groupAt(group, wide)

    fun move(block: Block, wide: Boolean, anchor: Anchor) {
        val next = state.moved(block, wide, anchor)
        if (next == state) return
        state = next
        write(state)
    }

    fun restore(next: State) {
        if (next == state) return
        state = next
        write(state)
    }

    fun reset() = restore(State())

    companion object {
        private const val KEY_MUSIC_ANCHORS = "music_anchors"

        /** Set once the dock is a spot of its own; before that, anywhere on the bottom row was docked. */
        private const val DOCKS = "docks"

        val DEFAULT_CLOCK = Anchor(0f, 0f)
        val DEFAULT_LYRICS = Anchor(0f, 0.34f)
        val DEFAULT_NOW_PLAYING = Anchor(0f, 0.66f)
        val DEFAULT_GROUP = Anchor(0f, 1f)

        val DEFAULT_CLOCK_WIDE = Anchor(0f, 0f)
        val DEFAULT_NOW_PLAYING_WIDE = Anchor(0f, 1f)
        val DEFAULT_LYRICS_WIDE = Anchor(1f, 0.25f)
        val DEFAULT_GROUP_WIDE = Anchor(1f, 1f)

        private fun encodeMap(map: Map<Int, Anchor>) = JSONObject().apply {
            for ((k, v) in map) put(k.toString(), v.encode())
        }

        private fun decodeMap(obj: JSONObject?): Map<Int, Anchor> {
            if (obj == null) return emptyMap()
            val out = LinkedHashMap<Int, Anchor>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val idx = key.toIntOrNull() ?: continue
                val anchor = Anchor.decode(obj.optString(key)) ?: continue
                out[idx] = anchor
            }
            return out
        }

        private fun load(prefs: SharedPreferences): State {
            val raw = prefs.getString(KEY_MUSIC_ANCHORS, null) ?: return State()
            return try {
                val j = JSONObject(raw)
                fun lyrics(key: String, otherwise: Anchor): Anchor {
                    val at = Anchor.decode(j.optString(key)) ?: return otherwise
                    return if (!j.optBoolean(DOCKS) && at.row == 2) Anchor.Dock else at
                }
                State(
                    clock = Anchor.decode(j.optString("clock")) ?: DEFAULT_CLOCK,
                    clockWide = Anchor.decode(j.optString("clockWide")) ?: DEFAULT_CLOCK_WIDE,
                    lyrics = lyrics("lyrics", DEFAULT_LYRICS),
                    lyricsWide = lyrics("lyricsWide", DEFAULT_LYRICS_WIDE),
                    nowPlaying = Anchor.decode(j.optString("nowPlaying")) ?: DEFAULT_NOW_PLAYING,
                    nowPlayingWide = Anchor.decode(j.optString("nowPlayingWide")) ?: DEFAULT_NOW_PLAYING_WIDE,
                    groups = decodeMap(j.optJSONObject("groups")),
                    groupsWide = decodeMap(j.optJSONObject("groupsWide")),
                )
            } catch (_: JSONException) {
                State()
            }
        }
    }
}
