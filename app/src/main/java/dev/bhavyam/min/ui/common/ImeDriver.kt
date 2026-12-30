package dev.bhavyam.min.ui.common

import android.graphics.Insets
import android.os.CancellationSignal
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsAnimationControlListener
import android.view.WindowInsetsAnimationController
import kotlin.math.roundToInt

/**
 * Moves the keyboard ourselves, so it rises and falls on the same spring as whatever opens it
 * (and follows a finger while it pulls) instead of on the system's own curve. [begin] asks the
 * keyboard for control, [set] places it (0 hidden … 1 shown), [end] hands it back. Some keyboards
 * won't hand over control, or take it back midway: then [onRefused] runs at once, so the caller can
 * show or hide it the usual way without waiting for its own motion to finish.
 */
class ImeDriver(private val view: View, private val onRefused: () -> Unit) {

    private var controller: WindowInsetsAnimationController? = null
    private var cancel: CancellationSignal? = null
    private var progress = 0f

    private val listener = object : WindowInsetsAnimationControlListener {
        override fun onReady(c: WindowInsetsAnimationController, types: Int) {
            cancel = null
            controller = c
            place(c)
        }

        override fun onFinished(c: WindowInsetsAnimationController) {
            if (controller === c) controller = null
        }

        override fun onCancelled(c: WindowInsetsAnimationController?) {
            val ours = cancel?.isCanceled == true
            if (controller === c) controller = null
            cancel = null
            // Post so Android's InsetsController finishes unwinding cancelAnimation() before the
            // caller calls show()/hide(); calling them synchronously throws IllegalStateException.
            if (!ours) view.post { onRefused() }
        }
    }

    val isDriving get() = controller != null || cancel != null

    fun begin() {
        if (isDriving) return
        val signal = CancellationSignal()
        cancel = signal
        try {
            view.windowInsetsController?.controlWindowInsetsAnimation(WindowInsets.Type.ime(), -1, null, signal, listener)
        } catch (_: IllegalStateException) {
            // An existing IME animation is mid-cancellation; fall back to standard show/hide next frame.
            cancel = null
            view.post { onRefused() }
        }
    }

    fun set(p: Float) {
        progress = p.coerceIn(0f, 1f)
        controller?.let(::place)
    }

    /** Lets go at [shown]; false if the keyboard never handed over control. */
    fun end(shown: Boolean): Boolean {
        val c = controller
        if (c == null) {
            cancel?.cancel()
            cancel = null
            return false
        }
        controller = null
        if (c.isFinished || c.isCancelled) return false
        return try {
            c.finish(shown)
            true
        } catch (_: IllegalStateException) {
            false
        }
    }

    private fun place(c: WindowInsetsAnimationController) {
        if (c.isFinished || c.isCancelled) {
            if (controller === c) controller = null
            return
        }
        val hidden = c.hiddenStateInsets.bottom
        val shown = c.shownStateInsets.bottom
        try {
            c.setInsetsAndAlpha(Insets.of(0, 0, 0, (hidden + (shown - hidden) * progress).roundToInt()), 1f, progress)
        } catch (_: IllegalStateException) {
            if (controller === c) controller = null
            view.post { onRefused() }
        }
    }
}
