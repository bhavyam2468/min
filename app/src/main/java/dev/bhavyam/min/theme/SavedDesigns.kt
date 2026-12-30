package dev.bhavyam.min.theme

import android.content.SharedPreferences
import dev.bhavyam.min.Globals
import dev.bhavyam.min.groups.HomeGroup
import dev.bhavyam.min.groups.HomeGroups
import org.json.JSONArray
import org.json.JSONException

/**
 * One saved home screen design: its visual/layout [tokens] plus what was on home, in its [groups]
 * (null only for the oldest snapshots, which saved no home and leave it as it is), and the [photo]
 * behind it (its name on [Wallpaper]'s shelf; null: none, or saved before they had one).
 */
data class SavedDesign(
    val tokens: Tokens,
    val groups: List<HomeGroup>? = null,
    val photo: String? = null,
)

/**
 * The user's saved home designs, in the order they were kept. Stored in preferences as a JSON array
 * of [SavedDesign] snapshots so switching between looks (and what was on home) is instant and
 * survives restarts.
 */
class SavedDesigns internal constructor(
    initial: List<SavedDesign>,
    private val write: (List<SavedDesign>) -> Unit,
) {
    constructor(prefs: SharedPreferences) : this(
        initial = decode(prefs.getString(KEY, null)),
        write = { list -> prefs.edit().putString(KEY, encode(list)).apply() },
    )

    private val items = ArrayList<SavedDesign>(initial)

    /** Every saved design, oldest first. */
    val all: List<SavedDesign> get() = items

    val size: Int get() = items.size

    /** The photos they need. */
    val photos: Set<String> get() = items.mapNotNullTo(HashSet()) { it.photo }

    /** Index of the design matching [tokens], [groups] and [photo], or −1 if not saved. */
    fun indexOf(tokens: Tokens, groups: List<HomeGroup>, photo: String? = null): Int =
        items.indexOfFirst { it.tokens == tokens && (it.groups == null || it.groups == groups) && (it.photo == null || it.photo == photo) }

    /**
     * Save [design] if it is not already kept, and return its index. If the shelf is full
     * ([MAX_DESIGNS]), the oldest entry makes room so saving always succeeds.
     */
    fun save(design: SavedDesign): Int {
        val existing = items.indexOf(design)
        if (existing >= 0) return existing
        if (items.size >= MAX_DESIGNS) items.removeAt(0)
        items += design
        persist()
        return items.lastIndex
    }

    /** Remove the saved design at [index], if valid. */
    fun remove(index: Int): Boolean {
        if (index !in items.indices) return false
        items.removeAt(index)
        persist()
        return true
    }

    private fun persist() = write(items)

    companion object {
        private const val KEY = "saved_designs"
        private const val GROUPS = "groups"
        private const val PHOTO = "photo"

        /** What older snapshots kept instead of groups: app keys, top to bottom. */
        private const val FAVORITES = "favorites"
        const val MAX_DESIGNS = 12

        internal fun encode(designs: List<SavedDesign>): String {
            val array = JSONArray()
            for (d in designs) {
                val obj = d.tokens.toJson()
                d.groups?.let { obj.put(GROUPS, HomeGroups.toJson(it)) }
                obj.putOpt(PHOTO, d.photo)
                array.put(obj)
            }
            return array.toString()
        }

        internal fun decode(raw: String?, base: Tokens = Globals.DEFAULT_TOKENS): List<SavedDesign> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val array = JSONArray(raw)
                val out = ArrayList<SavedDesign>(array.length())
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val groups = obj.optJSONArray(GROUPS)?.let(HomeGroups::fromJson)
                        ?: obj.optJSONArray(FAVORITES)?.let { a -> HomeGroups.fromAppKeys(List(a.length()) { a.optString(it) }) }
                    out += SavedDesign(Tokens.fromJson(obj, base), groups, obj.optString(PHOTO).ifEmpty { null })
                }
                out
            } catch (_: JSONException) {
                emptyList()
            }
        }
    }
}
