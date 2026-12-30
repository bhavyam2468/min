package dev.bhavyam.min.ui

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.View
import dev.bhavyam.min.Globals
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore

/**
 * Blur-to-focus: the launcher comes into focus (blur and zoom easing out) whenever it returns — from
 * an app or from the lock screen — and goes soft again while an app opens over it.
 * Progress 1 = fully blurred, 0 = sharp.
 */
class LaunchBlur(private val context: Context, private val target: View, private val settings: SettingsStore) {

    private val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    private val spring = Spring(PRECISION, ::apply)

    private val unlock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                focus()
            }
        }
    }

    init {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Context.RECEIVER_EXPORTED
        } else {
            0
        }
        context.registerReceiver(unlock, IntentFilter(Intent.ACTION_USER_PRESENT), flags)
        spring.snapTo(1f)
    }

    /** The launcher became visible: focus now, or as soon as the lock screen is gone. */
    fun onStart() = checkFocus()

    /** Resumed in the foreground: ensure we focus if not locked. */
    fun onResume() = checkFocus()

    /** Window gained focus: user is actively interacting with launcher, so it must not be locked or blurred. */
    fun onWindowFocusChanged(hasFocus: Boolean) {
        if (hasFocus) focus()
    }

    /** Home pressed or returned to home. */
    fun onNewIntent() = checkFocus()

    /** Hidden: start blurred next time, so returning always plays the focus animation. */
    fun onStop() = spring.snapTo(1f)

    /** In focus at once: something else is bringing home in. */
    fun clear() = spring.snapTo(0f)

    /** What looked like an app opening was shown in min after all: focus again. */
    fun stay() = checkFocus()

    /** An app is opening over the launcher. */
    fun out() = spring.animateTo(1f, settings.spring(SettingsRegistry.BLUR_MOTION))

    fun release() {
        try {
            context.unregisterReceiver(unlock)
        } catch (_: IllegalArgumentException) {
            // already unregistered
        }
    }

    /** Focus now unless the lock screen is up: then [unlock] focuses once it's gone. */
    private fun checkFocus() {
        if (!keyguard.isKeyguardLocked) focus()
    }

    private fun focus() = spring.animateTo(0f, settings.spring(SettingsRegistry.BLUR_MOTION))

    private fun apply(p: Float) {
        val opening = settings[SettingsRegistry.OPENING]
        val radius = p * Globals.Motion.OPENING_BLUR[opening] * target.resources.displayMetrics.density
        target.setRenderEffect(if (radius >= MIN_RADIUS) RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP) else null)
        val scale = 1f + p * Globals.Motion.OPENING_ZOOM[opening]
        target.scaleX = scale
        target.scaleY = scale
    }

    private companion object {
        const val PRECISION = 0.001f
        const val MIN_RADIUS = 0.5f
    }
}
