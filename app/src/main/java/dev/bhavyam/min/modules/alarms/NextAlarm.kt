package dev.bhavyam.min.modules.alarms

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.signals.Signal
import java.util.Date

/** The next alarm in home's corner, once it is less than [SOON_MS] off; a tap opens it in the clock app. */
internal class NextAlarm(private val host: ModuleHost) {

    private val alarms = host.context.getSystemService(AlarmManager::class.java)
    private val lookAgain = Runnable { look() }

    init {
        host.context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = look()
        }, IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED))
        look()
    }

    private fun look() {
        host.main.removeCallbacks(lookAgain)
        val next = alarms.nextAlarmClock
        val left = (next?.triggerTime ?: 0L) - System.currentTimeMillis()
        if (next == null || left <= 0L) return host.signals.drop(ID)
        if (left > SOON_MS) {
            host.signals.drop(ID)
            host.main.postDelayed(lookAgain, left - SOON_MS)
            return
        }
        val at = DateFormat.getTimeFormat(host.context).format(Date(next.triggerTime))
        host.signals.raise(Signal(ID, Signal.Rank.Alarm, Icons.alarm, at, isOn = false, opens = true) { context, view ->
            next.showIntent?.let { Launch.open(context, view, it, TAG) }
        })
        host.main.postDelayed(lookAgain, left)
    }

    private companion object {
        const val ID = "alarm"
        const val SOON_MS = 60 * 60 * 1000L
        const val TAG = "min/alarms"
    }
}
