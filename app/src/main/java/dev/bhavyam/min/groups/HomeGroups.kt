package dev.bhavyam.min.groups

import android.content.SharedPreferences
import dev.bhavyam.min.apps.AppEntry
import dev.bhavyam.min.search.Usage
import dev.bhavyam.min.theme.Anchor
import dev.bhavyam.min.theme.Tokens
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

/**
 * One block on home besides the clock: a [name] (empty: none shown) and the ids of what's in it, top
 * to bottom. It sits at its own spot on home's grid ([at], and [atWide]
 * when the screen is wider than tall); a group without one sits at the tokens' apps spot. [nameStep]
 * sizes its name up or down the ramp, independently of its rows. [form] says whether its things show
 * as names, icons or both, and [tint] what colour the icons are; icons alone stand [columns] to a line,
 * [spread] steps apart: 0 side by side, [SPREAD_DOTS] as far as home's dots, less closer still, more only
 * its lines farther. [look] is its
 * rows' own shape, size, spacing and typeface, once it has been given one.
 */
data class HomeGroup(
    val name: String,
    val items: List<String>,
    val at: Anchor? = null,
    val atWide: Anchor? = null,
    val nameStep: Int = 0,
    val form: RowForm = RowForm.Names,
    val tint: IconTint = IconTint.Ink,
    val columns: Int = COLUMNS,
    val spread: Int = SPREAD_DOTS,
    val look: GroupLook? = null,
) {
    fun at(wide: Boolean) = if (wide) atWide ?: at else at

    companion object {
        /** How far a name can be sized down or up, in steps of [dev.bhavyam.min.Globals.Type.NAME_STEP_RATIO]. */
        const val NAME_STEP_MIN = -3
        const val NAME_STEP_MAX = 3

        const val COLUMNS = 4
        const val SPREAD_MIN = -4
        const val SPREAD_DOTS = 6
        const val SPREAD_MAX = 16
    }
}

/** How a group's things show. */
enum class RowForm {
    Names, Both, Icons;

    val hasIcons get() = this != Names
    val next get() = entries[(ordinal + 1) % entries.size]
}

/** An icon's colour: the text's (white or black, by what is behind it), the quiet grey, the apps' colour, or an app's own icon as it is. */
enum class IconTint { Ink, Quiet, Accent, Own }

/**
 * Where something lands: before [index] in group [group]. [group] == the group count starts a new
 * block at [at] (in the orientation it was dropped in).
 */
data class Slot(val group: Int, val index: Int, val at: Anchor? = null)

/**
 * What's on home besides the clock: blocks of anything search can find again — apps, a brightness
 * level, the flashlight, a contact, a file — each stored by its search id, each block at its own spot.
 * Favorites were the first group of apps, and are read into one on first run. A group left empty goes away.
 *
 * What is on home is the same whichever way up the phone is; how each block looks and where it stands
 * is its own for each ([turn]).
 *
 * Pure list edits; [write] keeps every change and listeners are told after it.
 */
class HomeGroups internal constructor(
    initial: List<HomeGroup>,
    private val write: (List<HomeGroup>) -> Unit,
    private val isSeeded: () -> Boolean,
    private val markSeeded: () -> Unit,
    initialWide: List<HomeGroup>? = null,
    private val writeWide: (List<HomeGroup>) -> Unit = {},
) {
    constructor(prefs: SharedPreferences) : this(
        initial = load(prefs),
        write = { prefs.edit().putString(KEY, encode(it)).apply() },
        isSeeded = { prefs.getBoolean(SEEDED, false) },
        markSeeded = { prefs.edit().putBoolean(SEEDED, true).apply() },
        initialWide = prefs.getString(KEY_WIDE, null)?.let(::decode),
        writeWide = { prefs.edit().putString(KEY_WIDE, encode(it)).apply() },
    )

    private var groups: List<HomeGroup> = initial.filter { it.items.isNotEmpty() }

    /** The blocks as they are the other way up, always holding the same things (null: never seen that way up). */
    private var other: List<HomeGroup>? = initialWide?.let { dressedAs(groups, it) }
    private var wide = false
    private val listeners = ArrayList<() -> Unit>()

    val all: List<HomeGroup> get() = groups

    operator fun contains(id: String) = groups.any { id in it.items }

    /**
     * Puts [id] at [slot], taking it out of wherever it was first (so this is also a move).
     */
    fun place(id: String, slot: Slot, wide: Boolean = false) {
        val from = locate(id)
        val next = groups.map { g -> g.copy(items = g.items.filter { it != id }) }.toMutableList()
        var group = slot.group
        var index = slot.index
        // Taking it out above its new place in the same group shifts that place up by one.
        if (from != null && from.group == group && from.index < index) index--
        if (group >= next.size) {
            next += HomeGroup("", listOf(id), at = slot.at.takeUnless { wide }, atWide = slot.at.takeIf { wide })
            group = next.lastIndex
        } else {
            val items = next[group].items.toMutableList()
            items.add(index.coerceIn(0, items.size), id)
            next[group] = next[group].copy(items = items)
        }
        set(next)
    }

    /** Adds [id] to the end of the first group (or starts one), if it isn't on home yet. */
    fun add(id: String) {
        if (id in this) return
        place(id, Slot(0, groups.firstOrNull()?.items?.size ?: 0))
    }

    fun remove(id: String) {
        if (id in this) set(groups.map { g -> g.copy(items = g.items.filter { it != id }) })
    }

    fun rename(group: Int, name: String) {
        if (group !in groups.indices || groups[group].name == name) return
        set(groups.mapIndexed { i, g -> if (i == group) g.copy(name = name.trim()) else g })
    }

    /** Moves [group] to [anchor], in the current orientation only. */
    fun move(group: Int, wide: Boolean, anchor: Anchor) {
        if (group !in groups.indices) return
        set(groups.mapIndexed { i, g -> if (i != group) g else if (wide) g.copy(atWide = anchor) else g.copy(at = anchor) })
    }

    /** Sizes [group]'s name to [step] (clamped to the ramp). */
    fun resizeName(group: Int, step: Int) {
        val s = step.coerceIn(HomeGroup.NAME_STEP_MIN, HomeGroup.NAME_STEP_MAX)
        if (group !in groups.indices || groups[group].nameStep == s) return
        set(groups.mapIndexed { i, g -> if (i == group) g.copy(nameStep = s) else g })
    }

    /** Changes how [group] shows its things: names, icons, their colour or their grid. */
    fun restyle(group: Int, edit: (HomeGroup) -> HomeGroup) {
        val now = groups.getOrNull(group) ?: return
        val next = edit(now)
        if (next != now) set(groups.mapIndexed { i, g -> if (i == group) next else g })
    }

    /**
     * Before the first group's look (which is the tokens') changes: every other group that was only
     * following it keeps what it wears now, in [tokens], as its own.
     */
    fun partLooks(tokens: Tokens) {
        val worn = GroupLook.of(tokens)
        val next = groups.mapIndexed { i, g -> if (i == 0) g.copy(look = null) else if (g.look == null) g.copy(look = worn) else g }
        if (next != groups) set(next)
    }

    /** Every group follows the tokens again (home was given a whole new look). */
    fun shareLook() = replaceAll(groups.map { it.copy(look = null) })

    /** Replaces everything (a saved home design was picked). */
    fun replaceAll(next: List<HomeGroup>) {
        if (next != groups) set(next)
    }

    /** Where [id] is now, or null. */
    fun locate(id: String): Slot? {
        for ((g, group) in groups.withIndex()) {
            val i = group.items.indexOf(id)
            if (i >= 0) return Slot(g, i)
        }
        return null
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /**
     * On a fresh install, a first group of a few common apps by name: the first label found from each
     * kind, anything missing skipped. Runs once; after that home holds only what the user put there.
     */
    fun seedOnce(apps: List<AppEntry>) {
        if (isSeeded() || apps.isEmpty()) return
        markSeeded()
        if (groups.isNotEmpty()) return
        val picked = DEFAULTS.mapNotNull { names ->
            names.firstNotNullOfOrNull { name -> apps.firstOrNull { it.label.lowercase(Locale.ROOT) == name } }?.id
        }.distinct()
        if (picked.isNotEmpty()) set(listOf(HomeGroup("", picked)))
    }

    /** The phone was turned: the blocks look and stand as they do that way up. */
    fun turn(wide: Boolean) {
        if (wide == this.wide) return
        this.wide = wide
        val now = groups
        groups = other ?: now
        other = now
        for (i in listeners.indices) listeners[i]()
    }

    private fun set(next: List<HomeGroup>) {
        groups = next.filter { it.items.isNotEmpty() }
        keep(groups, wide)
        other = other?.let { dressedAs(groups, it) }?.also { keep(it, !wide) }
        for (i in listeners.indices) listeners[i]()
    }

    private fun keep(list: List<HomeGroup>, wide: Boolean) = if (wide) writeWide(list) else write(list)

    companion object {
        private const val KEY = "home_groups"
        private const val KEY_WIDE = "home_groups_wide"

        /** What [groups] hold, looking and standing as the blocks of [looks] that held most of the same. */
        internal fun dressedAs(groups: List<HomeGroup>, looks: List<HomeGroup>): List<HomeGroup> {
            val left = looks.toMutableList()
            return groups.map { g ->
                val was = left.maxByOrNull { l -> l.items.count(g.items::contains) }?.takeIf { l -> l.items.any(g.items::contains) }
                if (was == null) g else {
                    left -= was
                    was.copy(name = g.name, items = g.items)
                }
            }
        }
        private const val SEEDED = "favorites_seeded"

        /** Where favorites (app keys, one per line) were kept before groups. */
        private const val OLD_FAVORITES = "favorites"
        private const val OLD_SEPARATOR = "\n"

        private const val NAME = "name"
        private const val ITEMS = "items"
        private const val AT = "at"
        private const val AT_WIDE = "atWide"
        private const val NAME_STEP = "nameStep"
        private const val FORM = "form"
        private const val TINT = "tint"
        private const val COLUMNS = "columns"
        private const val SPREAD = "spread"
        private const val LOOK = "look"

        private val DEFAULTS = listOf(
            listOf("phone", "dialer"),
            listOf("messages", "messaging", "sms"),
            listOf("chrome", "browser", "firefox", "internet", "brave"),
            listOf("camera"),
            listOf("photos", "gallery"),
        )

        private fun load(prefs: SharedPreferences): List<HomeGroup> {
            prefs.getString(KEY, null)?.let { return decode(it) }
            return fromAppKeys(prefs.getString(OLD_FAVORITES, null)?.split(OLD_SEPARATOR).orEmpty())
        }

        /** Favorites as they were kept before groups (app keys, top to bottom), as one unnamed group. */
        fun fromAppKeys(keys: List<String>): List<HomeGroup> {
            val ids = keys.filter { it.isNotEmpty() }.map { Usage.APP_PREFIX + it }
            return if (ids.isEmpty()) emptyList() else listOf(HomeGroup("", ids))
        }

        fun toJson(groups: List<HomeGroup>) = JSONArray().apply {
            for (g in groups) put(
                JSONObject().put(NAME, g.name).put(ITEMS, JSONArray(g.items))
                    .putOpt(AT, g.at?.encode()).putOpt(AT_WIDE, g.atWide?.encode()).put(NAME_STEP, g.nameStep)
                    .put(FORM, g.form.name).put(TINT, g.tint.name).put(COLUMNS, g.columns).put(SPREAD, g.spread)
                    .putOpt(LOOK, g.look?.toJson()),
            )
        }

        fun fromJson(array: JSONArray): List<HomeGroup> = List(array.length()) { i ->
            val o = array.optJSONObject(i)
            val items = o?.optJSONArray(ITEMS) ?: JSONArray()
            HomeGroup(
                name = o?.optString(NAME).orEmpty(),
                items = List(items.length()) { items.optString(it) }.filter { it.isNotEmpty() },
                at = Anchor.decode(o?.optString(AT)),
                atWide = Anchor.decode(o?.optString(AT_WIDE)),
                nameStep = (o?.optInt(NAME_STEP) ?: 0).coerceIn(HomeGroup.NAME_STEP_MIN, HomeGroup.NAME_STEP_MAX),
                form = RowForm.entries.firstOrNull { it.name == o?.optString(FORM) } ?: RowForm.Names,
                tint = IconTint.entries.firstOrNull { it.name == o?.optString(TINT) } ?: IconTint.Ink,
                columns = (o?.optInt(COLUMNS, HomeGroup.COLUMNS) ?: HomeGroup.COLUMNS).coerceAtLeast(1),
                spread = (o?.optInt(SPREAD, HomeGroup.SPREAD_DOTS) ?: HomeGroup.SPREAD_DOTS).coerceIn(HomeGroup.SPREAD_MIN, HomeGroup.SPREAD_MAX),
                look = GroupLook.fromJson(o?.optJSONObject(LOOK)),
            )
        }.filter { it.items.isNotEmpty() }

        private fun encode(groups: List<HomeGroup>) = toJson(groups).toString()

        private fun decode(raw: String): List<HomeGroup> = try {
            fromJson(JSONArray(raw))
        } catch (_: JSONException) {
            emptyList()
        }
    }
}
