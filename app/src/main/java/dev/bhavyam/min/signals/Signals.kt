package dev.bhavyam.min.signals

import android.content.Context
import android.view.View
import dev.bhavyam.min.icons.Icons

/**
 * Something going on right now that home's corner can show (the flashlight is on, a call is under way).
 * [label] says it in a word or two. [tap] is what touching it does; without one it only tells.
 */
class Signal(
    val id: String,
    val rank: Rank,
    val glyph: Icons.Icon,
    val label: String,
    /** Whether it wears the accent: something is on, not just said. */
    val isOn: Boolean = true,
    /** Whether [tap] opens something over the launcher, so home blurs as it goes. */
    val opens: Boolean = false,
    /** News, not a state: once home was left with it showing, it has been seen. */
    val isNews: Boolean = false,
    val tap: ((Context, View) -> Unit)? = null,
) {
    /** What matters most first: when several things go on at once, the corner rests on the first. */
    enum class Rank { Call, Directions, Order, Timer, Microphone, Torch, LowBattery, Event, Notification, Offline, Alarm, DoNotDisturb, Hotspot, Music, Download, Headphones, Charging, MusicReady }

    internal fun looksLike(o: Signal) = rank == o.rank && glyph === o.glyph && label == o.label && isOn == o.isOn
}

/** Everything going on now. Modules [raise] and [drop] what they know of; the corner listens. Main thread only. */
class Signals {
    private val raised = ArrayList<Signal>()
    private val listeners = ArrayList<(Signal?) -> Unit>()

    /** What matters most first. */
    val now: List<Signal> get() = raised

    /** Something goes on, or changed what it says. Listeners get it when it just began. */
    fun raise(signal: Signal) {
        val i = raised.indexOfFirst { it.id == signal.id }
        val same = i >= 0 && raised[i].looksLike(signal)
        if (i >= 0) raised[i] = signal else raised += signal
        if (same) return
        raised.sortBy { it.rank }
        // News is new every time, even from where the last came from.
        tell(signal.takeIf { i < 0 || it.isNews })
    }

    fun drop(id: String) {
        if (raised.removeAll { it.id == id }) tell(null)
    }

    /** Home was left: its news has been seen. */
    fun seen() {
        if (raised.removeAll { it.isNews }) tell(null)
    }

    fun addListener(listener: (Signal?) -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: (Signal?) -> Unit) {
        listeners -= listener
    }

    private fun tell(began: Signal?) {
        for (i in listeners.indices) listeners[i](began)
    }
}
