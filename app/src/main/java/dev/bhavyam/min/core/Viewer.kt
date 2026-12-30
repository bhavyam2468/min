package dev.bhavyam.min.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View

/**
 * Shows a file inside min when min can (a photo, whole), and hands it to another app otherwise. The app is the viewer; a source just calls [open].
 */
fun interface Viewer {
    /** Shows [uri] here; false when min can't (or the user would rather another app did). */
    fun view(source: View?, uri: Uri, mime: String, title: String): Boolean

    companion object {
        fun open(context: Context, source: View?, uri: Uri, mime: String, title: String, tag: String) {
            if ((context.applicationContext as? Viewer)?.view(source, uri, mime, title) == true) return
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Launch.start(context, source, intent, tag)
        }
    }
}
