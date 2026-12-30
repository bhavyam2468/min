package dev.bhavyam.min.search

import android.content.Context
import android.view.View
import dev.bhavyam.min.core.Share
import dev.bhavyam.min.core.Thumbnail
import dev.bhavyam.min.icons.Icons

/**
 * Something search can take you to: an app, a person, a chat inside an app, a setting, a file, an
 * answer. Items are built once (when their source loads) and reused on every keystroke.
 */
interface SearchItem {
    /** Stable across reloads and restarts: usage and query memory are stored under it. */
    val id: String

    val title: String

    /** The name where room is tight (a row of chips): "YouTube" for "Search YouTube". */
    val shortTitle: String get() = title

    /** A short second fact, shown muted beside the title ("WhatsApp", "Downloads", "12 × 7"). */
    val detail: String? get() = null

    /** A few lines that answer the query outright (a definition, a summary), shown beneath the name. */
    val summary: String? get() = null

    /** A colour shown as a swatch beside the name (a colour code that was typed). */
    val swatch: Int? get() = null

    /** A level it can be set to right in the row (brightness, a volume): a track to drag along. */
    val level: Level? get() = null

    /** Things to tick off, ticked right in the row (the tasks). */
    val checklist: Checklist? get() = null

    /** Whether [detail] says how something is right now (On, 54%, 9 GB free): home shows it beside the name. */
    val isLive: Boolean get() = false

    /** Whether doing it turns something on or off right there, and whether that is on now. */
    val isSwitch: Boolean get() = false
    val isOn: Boolean get() = false

    /** A small picture of it (a photo, a document's first page), shown beside its name. */
    val thumbnail: Thumbnail? get() = null

    /** A photo: shown whole under its name (from [thumbnail]) rather than small beside it. */
    val isPhoto: Boolean get() = false

    /** What sharing it sends (holding it offers Share), or null when there is nothing to share. */
    val share: Share? get() = null

    /** The names it is found by, best first; the matcher takes the best of them. */
    val keys: Array<SearchKey>

    /** What was said in it (a conversation's messages): it is found by that too, but never as the answer. */
    val mentions: SearchKey? get() = null

    /** Someone: shown by their initial when there is no picture of them. */
    val isPerson: Boolean get() = false

    /** What it can do, the usual default first. More than one, and the first tap offers them. */
    val actions: List<ItemAction>
}

/** One thing an item can do: open, call, chat on WhatsApp, copy… */
class ItemAction(
    /** Stable within its item: which action a person is usually reached by is learned by it. */
    val id: String,
    val label: String,
    /** What it does, at a glance: worn by its chip, and by the search bar when it is what Enter does. */
    val glyph: Icons.Icon,
    /** Whether it opens something over the launcher (an app, a page), so home blurs as it goes; false for what happens in place (copy, the flashlight). */
    val opens: Boolean = true,
    private val start: (Context, View?) -> Unit,
) {
    /** [source] is the tapped view, when there is one (it anchors the launch animation). */
    fun run(context: Context, source: View?) = start(context, source)
}

/** A setting with a level, set by dragging along its row. */
interface Level {
    /** Where it is now: 0 … 1. */
    val value: Float

    /** How many steps it moves in (a volume's 15), each felt as a tick; 0 for smooth. */
    val steps: Int

    /** Sets it to [value] (0 … 1). False when the phone won't let min set it yet (a permission is missing). */
    fun set(value: Float): Boolean
}

/** A list of things to do, each ticked off by touching it. */
interface Checklist {
    val size: Int
    fun text(i: Int): String
    fun isDone(i: Int): Boolean

    /** Ticks entry [i], or unticks it. */
    fun toggle(i: Int)
}
