package dev.bhavyam.min.names

import android.content.ContentResolver
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * The names the user gave things, so search finds them by those names: any result search can find
 * again ([Target.Item]), a link ([Target.Link]), or a file shared into min and kept in its own
 * storage ([Target.Kept]: a photo, a PDF, a recording). One name, one thing; naming a thing again
 * renames it. Kept in the preferences; [listeners] hear of every change.
 */
class Names(private val prefs: SharedPreferences, filesDir: File) {

    sealed class Target {
        /** A result, by its id. */
        class Item(val id: String) : Target()
        class Link(val url: String) : Target()
        /** A file in [dir], of type [mime]. */
        class Kept(val file: String, val mime: String) : Target()
    }

    class Name(val name: String, val target: Target)

    /** Where kept files live (served by [KeptFiles]). */
    val dir = File(filesDir, KEPT_DIR)

    @Volatile
    var all: List<Name> = read()
        private set

    private val listeners = ArrayList<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    /** The name [id] goes by, if it has one. */
    fun nameOf(id: String) = all.firstOrNull { (it.target as? Target.Item)?.id == id }?.name

    /** Calls [target] [name], replacing whatever had that name and any name it had before. */
    fun add(name: String, target: Target) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val kept = all.filterNot { it.name.equals(clean, ignoreCase = true) || same(it.target, target) }
        all.filterNot { it in kept || same(it.target, target) }.forEach(::forget)
        all = kept + Name(clean, target)
        save()
    }

    fun remove(name: Name) {
        forget(name)
        all = all - name
        save()
    }

    /**
     * Copies what [uri] points to into min's own storage, so it stays even when the app that shared
     * it forgets it. Slow (disk): call on a background thread. Returns its target and its own name.
     */
    fun keep(resolver: ContentResolver, uri: Uri): Pair<Target.Kept, String>? {
        val mime = resolver.getType(uri) ?: ANY
        val shown = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { ".$it" }.orEmpty()
        val file = File(dir.apply { mkdirs() }, UUID.randomUUID().toString() + ext)
        return try {
            resolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } } ?: return null
            Target.Kept(file.name, mime) to shown.substringBeforeLast('.')
        } catch (e: IOException) {
            Log.w(TAG, "couldn't keep what was shared", e)
            file.delete()
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "not allowed to read what was shared", e)
            null
        }
    }

    private fun same(a: Target, b: Target) = when {
        a is Target.Item && b is Target.Item -> a.id == b.id
        a is Target.Link && b is Target.Link -> a.url == b.url
        a is Target.Kept && b is Target.Kept -> a.file == b.file
        else -> false
    }

    /** A kept file goes with its name. */
    private fun forget(name: Name) {
        (name.target as? Target.Kept)?.let { File(dir, it.file).delete() }
    }

    private fun save() {
        val arr = JSONArray()
        for (n in all) {
            val o = JSONObject().put(NAME, n.name)
            when (val t = n.target) {
                is Target.Item -> o.put(ITEM, t.id)
                is Target.Link -> o.put(LINK, t.url)
                is Target.Kept -> o.put(FILE, t.file).put(MIME, t.mime)
            }
            arr.put(o)
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
        for (i in listeners.indices) listeners[i]()
    }

    private fun read(): List<Name> = try {
        val arr = JSONArray(prefs.getString(KEY, null) ?: return emptyList())
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val target = when {
                o.has(ITEM) -> Target.Item(o.getString(ITEM))
                o.has(LINK) -> Target.Link(o.getString(LINK))
                o.has(FILE) -> Target.Kept(o.getString(FILE), o.optString(MIME, ANY))
                else -> return@mapNotNull null
            }
            Name(o.optString(NAME).ifBlank { return@mapNotNull null }, target)
        }
    } catch (e: JSONException) {
        Log.w(TAG, "names unreadable; starting empty", e)
        emptyList()
    }

    private companion object {
        const val KEY = "names"
        const val KEPT_DIR = "kept"
        const val NAME = "name"
        const val ITEM = "item"
        const val LINK = "link"
        const val FILE = "file"
        const val MIME = "mime"
        const val ANY = "*/*"
        const val TAG = "min/names"
    }
}
