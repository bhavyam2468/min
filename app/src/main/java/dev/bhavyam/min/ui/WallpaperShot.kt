package dev.bhavyam.min.ui

import android.annotation.TargetApi
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController

/**
 * How min gets a picture of the phone's wallpaper without being let into the user's files: everything
 * leaves the screen but the wallpaper, the user is counted down to a screenshot ([ShotCue]), and picks it. Android's own picker
 * hands over that one picture and nothing else.
 */
class WallpaperShot(
    private val activity: Activity,
    private val root: View,
    private val cueOf: () -> ShotCue,
    private val onShot: (Uri) -> Unit,
    /** Off to the picker: another app is in front until something is picked. */
    private val onLeaving: () -> Unit,
    private val onOver: () -> Unit,
) {

    /** Only the wallpaper is on the screen now. */
    var isBare = false
        private set
    private var watcher: Any? = null
    private var cue: ShotCue? = null
    private val pickIt = Runnable { pick() }

    fun start() {
        if (isBare) return
        isBare = true
        root.visibility = View.INVISIBLE
        activity.window.insetsController?.let {
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            it.hide(WindowInsets.Type.systemBars())
        }
        cue = cueOf().also {
            (activity.window.decorView as ViewGroup).addView(it, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            it.begin(again = false)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) watch()
    }

    /** From Android 14 min is told of a screenshot; before that a touch says it has been taken. */
    @TargetApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun watch() {
        // One taken too early has the words in it: they are said again.
        val seen = Activity.ScreenCaptureCallback { if (cue?.isClear == true) root.postDelayed(pickIt, SAVED_MS) else cue?.begin(again = false) }
        activity.registerScreenCaptureCallback(activity.mainExecutor, seen)
        watcher = seen
    }

    /** The empty screen was touched: the screenshot has been taken. */
    fun touched() {
        if (cue?.isClear == true) pick()
    }

    /** Everything is back on the screen. */
    fun end() {
        if (!isBare) return
        isBare = false
        root.removeCallbacks(pickIt)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) (watcher as? Activity.ScreenCaptureCallback)?.let(activity::unregisterScreenCaptureCallback)
        watcher = null
        cue?.let { (it.parent as? ViewGroup)?.removeView(it) }
        cue = null
        root.visibility = View.VISIBLE
        activity.window.insetsController?.show(WindowInsets.Type.navigationBars())
        onOver()
    }

    /** Off to pick the screenshot, the newest picture there is. */
    private fun pick() {
        end()
        onLeaving()
        val ask = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Intent(MediaStore.ACTION_PICK_IMAGES)
        else Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        try {
            @Suppress("DEPRECATION")
            activity.startActivityForResult(ask, REQUEST)
        } catch (e: ActivityNotFoundException) {
            Log.w("min/shot", "nothing picks a picture", e)
        }
    }

    /** Whether [requestCode] was this asking; if a picture was picked, it is handed on. */
    fun onResult(requestCode: Int, data: Intent?): Boolean {
        if (requestCode != REQUEST) return false
        data?.data?.let(onShot)
        return true
    }

    private companion object {
        const val REQUEST = 7201

        /** The phone needs a moment to save a screenshot before the picker can show it. */
        const val SAVED_MS = 1100L
    }
}
