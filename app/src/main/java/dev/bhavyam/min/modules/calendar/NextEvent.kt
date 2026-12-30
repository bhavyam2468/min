package dev.bhavyam.min.modules.calendar

import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.signals.Signal

/** The event about to begin in home's corner, from [SOON_MS] before until it does; a tap opens it. */
internal class NextEvent(private val host: ModuleHost, private val events: () -> List<CalendarEvent>) {

    private val lookAgain = Runnable { look() }

    /** Events changed, or time has come. */
    fun look() {
        host.main.removeCallbacks(lookAgain)
        val now = System.currentTimeMillis()
        val next = events().filter { (it.starts ?: 0L) > now }.minByOrNull { it.starts ?: Long.MAX_VALUE }
        val left = (next?.starts ?: return host.signals.drop(ID)) - now
        if (left > SOON_MS) {
            host.signals.drop(ID)
            host.main.postDelayed(lookAgain, left - SOON_MS)
            return
        }
        host.signals.raise(Signal(ID, Signal.Rank.Event, Icons.calendar, next.title, opens = true) { context, view -> next.actions[0].run(context, view) })
        host.main.postDelayed(lookAgain, left)
    }

    private companion object {
        const val ID = "event"
        const val SOON_MS = 10 * 60 * 1000L
    }
}
