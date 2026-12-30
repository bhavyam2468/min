package dev.bhavyam.min.modules.systemsettings

import android.os.SystemClock
import android.util.Log
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One thing about how the phone is (battery, storage, Wi-Fi…), read on [background]: some take
 * seconds (free storage is counted), and a row showing it must never wait. [now] answers at once
 * with the last reading and, when that is older than [FRESH_MS], reads again; a reading that
 * differs from the last runs [changed], so the rows showing it are drawn again.
 */
internal class Reading(
    private val read: () -> String?,
    private val background: Executor,
    private val changed: () -> Unit,
) {
    @Volatile
    private var value: String? = null

    @Volatile
    private var readAt = 0L
    private val reading = AtomicBoolean(false)
    private val readNow = Runnable {
        val next = try {
            read()
        } catch (e: Exception) { // a state the phone keeps to itself or can't read
            Log.w(TAG, "can't read how the phone is", e)
            null
        }
        readAt = SystemClock.elapsedRealtime()
        val was = value
        value = next
        reading.set(false)
        if (next != was) changed()
    }

    /** The last reading (null before the first, or when the phone won't say). */
    fun now(): String? {
        val stale = readAt == 0L || SystemClock.elapsedRealtime() - readAt >= FRESH_MS
        if (stale && reading.compareAndSet(false, true)) background.execute(readNow)
        return value
    }

    private companion object {
        const val TAG = "min/settings"
        const val FRESH_MS = 4_000L
    }
}
