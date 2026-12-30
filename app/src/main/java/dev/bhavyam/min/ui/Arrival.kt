package dev.bhavyam.min.ui

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore

/**
 * Coming home from the lock screen. Both show the same photo, so while the phone unlocks min is
 * clear and the phone's own plain wallpaper simply stays; then min's effect washes in over it, and
 * home's blocks after it. [show] draws that: 0 nothing of min yet … 1 home as it is; [onHere] once it is.
 *
 * It waits only when the screen went off with home on it. Coming back from anywhere else, and with
 * unlocking switched off, [blur] brings home into focus instead.
 */
class Arrival(
    private val context: Context,
    private val root: View,
    private val blur: LaunchBlur,
    private val settings: SettingsStore,
    private val hasWallpaper: () -> Boolean,
    private val onHere: () -> Unit,
    private val show: (Float) -> Unit,
) {

    private val power = context.getSystemService(PowerManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val spring: Spring = Spring(PRECISION) { show(it.coerceIn(0f, 1f)) }.also {
        it.snapTo(1f)
        it.onRest = { if (isHere) onHere() }
    }

    /** Home was on screen when the screen went off, and has not come back since. */
    private var waiting = false

    /** Home is all there: not waiting for the lock screen, nor still washing in. */
    val isHere: Boolean get() = !waiting && !spring.isRunning && spring.value >= 1f

    /** When the user last got past the lock screen. */
    private var unlockedAt = 0L

    private val unlock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            unlockedAt = SystemClock.elapsedRealtime()
            play()
        }
    }

    /** Never leaves home blank: if nothing said the phone was unlocked, home arrives anyway. */
    private val fallback = Runnable { if (power.isInteractive && !keyguard.isKeyguardLocked) play() else again() }

    init {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Context.RECEIVER_EXPORTED else 0
        context.registerReceiver(unlock, IntentFilter(Intent.ACTION_USER_PRESENT), flags)
    }

    /** Home went away: if the screen went off, the next time it is seen is past the lock screen. */
    fun onStop() {
        root.removeCallbacks(fallback)
        waiting = !power.isInteractive && settings[SettingsRegistry.UNLOCK] != SettingsRegistry.UNLOCK_OFF && hasWallpaper()
        unlockedAt = 0L
        if (!waiting) return
        blur.clear()
        spring.snapTo(0f)
    }

    fun onStart() {
        if (!waiting) return
        // Unlocked a while ago into something else, and only now home: an ordinary return.
        if (unlockedAt != 0L && SystemClock.elapsedRealtime() - unlockedAt > JUST_NOW_MS) {
            waiting = false
            spring.snapTo(1f)
            return
        }
        again()
    }

    fun onResume() {
        if (waiting && !keyguard.isKeyguardLocked) play()
    }

    /** Home has the window's focus, or was touched: the lock screen is out of the way. */
    fun play() {
        if (!waiting) return
        waiting = false
        root.removeCallbacks(fallback)
        root.feel(Haptic.Arrive)
        spring.animateTo(1f, settings.spring(SettingsRegistry.UNLOCK_MOTION))
    }

    fun release() {
        root.removeCallbacks(fallback)
        context.unregisterReceiver(unlock)
    }

    private fun again() {
        root.removeCallbacks(fallback)
        root.postDelayed(fallback, FALLBACK_MS)
    }

    private companion object {
        const val PRECISION = 0.0005f

        /** An unlock this recent is the one that brought the user here. */
        const val JUST_NOW_MS = 1500L
        const val FALLBACK_MS = 500L
    }
}
