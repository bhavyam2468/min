package dev.bhavyam.min.modules.media

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore

/**
 * The music apps installed that can play from a search, in the order to offer them: Spotify, then
 * YouTube Music, then any other app that answers the same request. Asks the package manager, so
 * not for the main thread.
 */
internal object Players {

    fun installed(pm: PackageManager): List<Player> {
        val request = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
        val found = LinkedHashMap<String, Player>()
        for ((name, packageName) in PREFERRED) {
            if (pm.resolveActivity(Intent(request).setPackage(packageName), 0) != null) found[packageName] = Player(name, packageName)
        }
        for (info in pm.queryIntentActivities(request, PackageManager.MATCH_DEFAULT_ONLY)) {
            val packageName = info.activityInfo.packageName
            if (packageName !in found) found[packageName] = Player(info.loadLabel(pm).toString(), packageName)
        }
        return found.values.toList()
    }

    private val PREFERRED = listOf(
        "Spotify" to "com.spotify.music",
        "YouTube Music" to "com.google.android.apps.youtube.music",
    )
}
