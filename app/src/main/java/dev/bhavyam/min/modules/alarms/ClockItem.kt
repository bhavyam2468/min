package dev.bhavyam.min.modules.alarms

import android.content.Intent
import android.provider.AlarmClock
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * An alarm or timer the query asked for: the first action sets it without opening the clock app,
 * the second opens the clock app's own list. The title says what will happen, the detail when.
 */
internal class ClockItem private constructor(
    override val id: String,
    override val title: String,
    override val detail: String,
    set: Intent,
    list: String,
    glyph: Icons.Icon,
) : SearchItem {
    override val keys = emptyArray<SearchKey>()
    override val actions = listOf(
        ItemAction("set", title, glyph) { context, source -> Launch.start(context, source, set, TAG) },
        ItemAction("open", "Open clock", Icons.clock) { context, source -> Launch.start(context, source, Intent(list), TAG) },
    )

    companion object {
        private const val TAG = "min/alarms"

        fun of(request: ClockRequest, is24Hour: Boolean): ClockItem = when (request) {
            is ClockRequest.Alarm -> ClockItem(
                "answer:alarm", "Set alarm", request.label(is24Hour),
                Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, request.hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, request.minute)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
                AlarmClock.ACTION_SHOW_ALARMS, Icons.alarm,
            )
            is ClockRequest.Timer -> ClockItem(
                "answer:timer", "Start timer", request.label(),
                Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, request.seconds)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
                AlarmClock.ACTION_SHOW_TIMERS, Icons.timer,
            )
        }
    }
}
