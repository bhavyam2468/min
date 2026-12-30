package dev.bhavyam.min.about

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.util.Log
import dev.bhavyam.min.core.Http
import java.io.File
import java.io.IOException
import java.util.concurrent.Executor
import org.json.JSONException
import org.json.JSONObject

/**
 * Who makes min, as their GitHub profile says it: name, words and picture. Nothing about them is written
 * in the app but where to look. What was read last is kept, so it shows at once and without a connection.
 */
class Author(context: Context, private val prefs: SharedPreferences, private val background: Executor, private val main: Handler) {

    private val file = File(context.filesDir, "author")

    var name = prefs.getString(NAME, null) ?: LOGIN
        private set
    var words = prefs.getString(WORDS, null).orEmpty()
        private set
    var picture: Bitmap? = null
        private set

    /** Shows what is kept, then reads the profile again if that was not today; [onChange] runs on the main thread. */
    fun refresh(onChange: () -> Unit) {
        val stale = System.currentTimeMillis() - prefs.getLong(READ, 0L) !in 0 until DAY_MS
        if (picture != null && !stale) return
        background.execute {
            if (picture == null) show(onChange)
            if (stale && read()) show(onChange)
        }
    }

    private fun show(onChange: () -> Unit) {
        val kept = BitmapFactory.decodeFile(file.path)
        main.post {
            name = prefs.getString(NAME, null) ?: LOGIN
            words = prefs.getString(WORDS, null).orEmpty()
            picture = kept
            onChange()
        }
    }

    private fun read(): Boolean {
        try {
            val profile = JSONObject(Http.get(API) ?: return false)
            val fresh = File(file.path + ".new")
            val whole = Http.download(profile.getString("avatar_url") + SIZE) { input -> fresh.outputStream().use(input::copyTo) }
            if (whole) fresh.renameTo(file)
            prefs.edit()
                .putString(NAME, profile.textOr("name", LOGIN))
                .putString(WORDS, profile.textOr("bio", ""))
                .putLong(READ, System.currentTimeMillis())
                .apply()
            return true
        } catch (e: JSONException) {
            Log.w(TAG, "GitHub's answer isn't a profile", e)
        } catch (e: IOException) {
            Log.w(TAG, "couldn't read the profile", e)
        }
        return false
    }

    /** What [key] says, or [other] when it is missing, null or blank. */
    private fun JSONObject.textOr(key: String, other: String) = if (isNull(key)) other else optString(key).trim().ifEmpty { other }

    companion object {
        const val LOGIN = "bhavyam2468"
        const val PROFILE = "https://github.com/$LOGIN"
        private const val API = "https://api.github.com/users/$LOGIN"
        private const val SIZE = "&s=192"
        private const val TAG = "min/author"
        private const val NAME = "author_name"
        private const val WORDS = "author_words"
        private const val READ = "author_read"
        private const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
