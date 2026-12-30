package dev.bhavyam.min.modules.systemsettings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.Level
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import kotlin.math.sqrt

/**
 * Screen brightness as a result with a level to drag, and adaptive brightness as its action.
 * Android lets an app change them only once "Modify system settings" is allowed for it, so until
 * then dragging or tapping opens that page. The level follows the eye, not the raw number: the
 * square root of it, the way the phone's own slider feels even.
 */
internal class Brightness(private val context: Context) : SearchItem, Level {
    private val resolver get() = context.contentResolver
    private val allowed get() = Settings.System.canWrite(context)
    private var cachedAt = 0L
    private var cachedValue = 1f
    private var cachedAdaptive = false

    private fun refreshCache() {
        val now = SystemClock.elapsedRealtime()
        if (cachedAt != 0L && now - cachedAt < CACHE_MS) return
        cachedAt = now
        cachedValue = sqrt(Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, FULL) / FULL.toFloat())
        cachedAdaptive = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
    }

    override val id = "setting:brightness"
    override val title = "Brightness"
    override val isLive get() = true
    override val detail: String
        get() {
            refreshCache()
            return "${(cachedValue * PERCENT).toInt()}%" + if (cachedAdaptive) " · adaptive" else ""
        }
    override val keys = arrayOf("Brightness", "Settings brightness", "screen brightness", "dim", "bright", "adaptive brightness", "auto brightness")
        .map(::SearchKey).toTypedArray()
    override val level get() = this
    override val value: Float
        get() {
            refreshCache()
            return cachedValue
        }
    override val steps = 0

    override fun set(value: Float): Boolean {
        if (!allowed) return false
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, Math.round(value * value * (FULL - 1)) + 1)
        cachedAt = SystemClock.elapsedRealtime()
        cachedValue = value
        cachedAdaptive = false
        return true
    }

    override val actions = listOf(
        ItemAction("adaptive", "Adaptive", Icons.sun, opens = false) { context, source ->
            if (allowed) {
                cachedAt = 0L
                refreshCache()
                val mode = if (cachedAdaptive) Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL else Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, mode)
                cachedAt = 0L
            } else {
                allow(context, source)
            }
        },
        ItemAction("full", "Display settings", Icons.open) { context, source ->
            Launch.start(context, source, Intent(Settings.ACTION_DISPLAY_SETTINGS), TAG)
        },
    )

    private fun allow(context: Context, source: View?) =
        Launch.start(context, source, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.fromParts("package", context.packageName, null)), TAG)

    private companion object {
        const val FULL = 255
        const val PERCENT = 100
        const val CACHE_MS = 300L
        const val TAG = "min/settings"
    }
}
