package dev.bhavyam.min.core

import android.database.ContentObserver
import android.net.Uri
import android.util.Log
import dev.bhavyam.min.settings.Permissions

/**
 * An in-memory copy of data that lives in another app's content provider (calendar, messages,
 * photos…), so searching it is a plain loop over memory. It is read on the background executor
 * once [permission] is granted, read again when the provider reports a change (bursts settle
 * first) or when [refresh] is called (after a permission may have changed), and every new copy
 * runs [onChange] (by default: search runs its query again). A reload that was overtaken by a newer one is dropped.
 */
class LiveSnapshot<T>(
    private val host: ModuleHost,
    private val permission: String,
    private val uri: Uri,
    private val empty: T,
    private val onChange: () -> Unit = host::refreshSearch,
    private val read: () -> T,
) {
    @Volatile
    var value: T = empty
        private set

    /** Cached permission state: checked on [refresh] rather than on every keystroke. */
    @Volatile
    var isAllowed: Boolean = Permissions.isGranted(host.context, permission)
        private set

    private var observing = false
    private var generation = 0
    private val settle = Runnable { refresh() }
    private val observer = object : ContentObserver(host.main) {
        override fun onChange(selfChange: Boolean) {
            host.main.removeCallbacks(settle)
            host.main.postDelayed(settle, SETTLE_MS)
        }
    }

    /** Load (or reload) if permitted, forget everything if not. Safe to call whenever permission may have changed. */
    fun refresh() {
        val ticket = ++generation
        isAllowed = Permissions.isGranted(host.context, permission)
        if (!isAllowed) {
            publish(empty)
            return
        }
        if (!observing) {
            try {
                host.context.contentResolver.registerContentObserver(uri, true, observer)
                observing = true
            } catch (e: Exception) {
                Log.w(TAG, "couldn't observe $uri", e)
            }
        }
        host.background.execute {
            val loaded = try {
                read()
            } catch (e: Exception) { // revoked while loading, or provider quirk on this device
                Log.w(TAG, "couldn't read $uri", e)
                empty
            }
            host.main.post { if (ticket == generation) publish(loaded) }
        }
    }

    private fun publish(loaded: T) {
        value = loaded
        onChange()
    }

    private companion object {
        const val TAG = "min/snapshot"
        const val SETTLE_MS = 500L
    }
}
