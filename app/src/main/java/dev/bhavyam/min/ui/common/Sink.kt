package dev.bhavyam.min.ui.common

import android.view.View
import dev.bhavyam.min.motion.Spring
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore

/** Sinks [view], a card or a tile, a little while it is pressed. */
class Sink(private val view: View, private val settings: SettingsStore) {

    private val spring = Spring(PRECISION) {
        view.scaleX = it
        view.scaleY = it
    }.also { it.snapTo(1f) }

    fun set(pressed: Boolean) = spring.animateTo(if (pressed) PRESSED_SCALE else 1f, settings.spring(SettingsRegistry.CONTROL_MOTION))

    private companion object {
        const val PRECISION = 0.0005f
        const val PRESSED_SCALE = 0.97f
    }
}
