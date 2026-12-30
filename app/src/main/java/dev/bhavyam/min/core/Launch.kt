package dev.bhavyam.min.core

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.view.View
import dev.bhavyam.min.apps.LaunchOptions

/**
 * Starts what a search result points to: as a new task, growing out of the tapped [View]. An app
 * that is gone, or an intent the system won't let min send, is logged and ignored, never a crash.
 */
object Launch {
    fun start(context: Context, source: View?, intent: Intent, tag: String) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), LaunchOptions(source).bundle)
        } catch (e: ActivityNotFoundException) {
            Log.w(tag, "nothing handles ${intent.action} ${intent.type ?: ""}", e)
        } catch (e: SecurityException) {
            Log.w(tag, "not allowed: ${intent.action}", e)
        }
    }

    /** Opens the screen another app handed min as [intent]; false when it took that back. */
    fun open(context: Context, source: View?, intent: PendingIntent, tag: String): Boolean {
        val options = LaunchOptions(source).bundle
        // From Android 14 the app that sends someone else's intent has to say it may open a screen, or nothing happens.
        val allowed = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) options else {
            ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
                .apply { options?.let(::putAll) }
        }
        return try {
            intent.send(context, 0, null, null, null, null, allowed)
            true
        } catch (e: PendingIntent.CanceledException) {
            Log.w(tag, "what it opens is gone", e)
            false
        }
    }
}
