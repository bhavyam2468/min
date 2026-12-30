package dev.bhavyam.min.modules.systemsettings

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import dev.bhavyam.min.signals.Signal
import dev.bhavyam.min.signals.Signals

/**
 * The flashlight as a result: the action switches the back camera's torch, and the detail says
 * whether it is on. Android has no way to ask, only to be told, so the state comes from a
 * [CameraManager.TorchCallback], which also tells search to redraw when someone else switches it. While
 * it is on, home's corner says so, and a tap there puts it out.
 */
internal class Torch private constructor(
    private val manager: CameraManager,
    private val cameraId: String,
    main: Handler,
    private val signals: Signals,
    private val onChange: () -> Unit,
) : SearchItem {
    @Volatile private var on = false

    override val id = "setting:torch"
    override val title = "Flashlight"
    override val isLive get() = true
    override val isSwitch get() = true
    override val isOn get() = on
    override val detail get() = if (on) "On" else "Off"
    override val keys = arrayOf("Flashlight", "Torch", "Settings flashlight", "light", "flash").map(::SearchKey).toTypedArray()
    override val actions = listOf(
        ItemAction("toggle", "Toggle", Icons.flashlight, opens = false) { _, _ -> toggle() },
    )

    private fun toggle() {
        try {
            manager.setTorchMode(cameraId, !on)
        } catch (_: Exception) {
            // The camera is in use or gone: the torch simply doesn't change.
        }
    }

    init {
        manager.registerTorchCallback(object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(changedId: String, enabled: Boolean) {
                if (changedId != cameraId || enabled == on) return
                on = enabled
                if (on) signals.raise(Signal(id, Signal.Rank.Torch, Icons.flashlight, title) { _, _ -> toggle() }) else signals.drop(id)
                onChange()
            }
        }, main)
    }

    companion object {
        /** The torch of the back camera that has a flash, or null on a phone without one. Asks the camera service: not for the main thread. */
        fun find(manager: CameraManager, main: Handler, signals: Signals, onChange: () -> Unit): Torch? {
            val id = try {
                manager.cameraIdList.firstOrNull {
                    val c = manager.getCameraCharacteristics(it)
                    c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                        c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                }
            } catch (_: Exception) {
                null
            }
            return id?.let { Torch(manager, it, main, signals, onChange) }
        }
    }
}
