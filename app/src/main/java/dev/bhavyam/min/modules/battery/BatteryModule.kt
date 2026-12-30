package dev.bhavyam.min.modules.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.Settings
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.signals.Signal

/** The battery in home's corner: charging and how far along, or running low (a tap opens battery saver). */
object BatteryModule : Module {
    override val id = "battery"
    override val order = 310

    private const val CHARGING = "battery:charging"
    private const val LOW = "battery:low"
    private const val LOW_PERCENT = 15
    private const val FULL = 100
    private const val TAG = "min/battery"

    override fun install(host: ModuleHost) {
        // The system keeps the last one for whoever asks, so it also says how things are now.
        host.context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = changed(host, intent)
        }, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    private fun changed(host: ModuleHost, battery: Intent) {
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return
        val percent = level * FULL / scale
        val plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        if (plugged) {
            host.signals.raise(Signal(CHARGING, Signal.Rank.Charging, Icons.bolt, if (percent == FULL) "Charged" else "$percent%"))
        } else {
            host.signals.drop(CHARGING)
        }
        if (!plugged && percent <= LOW_PERCENT) {
            host.signals.raise(Signal(LOW, Signal.Rank.LowBattery, Icons.battery, "$percent% left", opens = true) { context, view ->
                Launch.start(context, view, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), TAG)
            })
        } else {
            host.signals.drop(LOW)
        }
    }
}
