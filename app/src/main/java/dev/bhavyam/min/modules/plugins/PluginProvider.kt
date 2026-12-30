package dev.bhavyam.min.modules.plugins

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.CancellationSignal
import android.util.Log
import dev.bhavyam.min.apps.LaunchOptions
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import dev.bhavyam.min.search.SearchProvider
import dev.bhavyam.min.settings.Toggle

/**
 * Results served by another app (see `docs/PLUGINS.md`), under the plugin's own label. Typing asks
 * the plugin's content provider on a background thread — debounced, and cancelled when the query
 * moves on — and its results join in when the answer arrives. min ranks the answer with its own matcher (so a plugin
 * can't claim the top spot unfairly) and only ever starts what a result points to as a plain,
 * new-task activity launch: no permission grants, no selectors, nothing inside min.
 */
class PluginProvider(
    private val host: ModuleHost,
    private val info: ProviderInfo,
    label: String,
    private val enabled: Toggle,
) : SearchProvider {

    private class PluginResult(authority: String, override val title: String, private val target: Intent) : SearchItem {
        override val id = "plugin:$authority:$title"
        override val keys = arrayOf(SearchKey(title))
        override val actions = listOf(
            ItemAction(OPEN, "Open", Icons.open) { context, source ->
                try {
                    context.startActivity(target, LaunchOptions(source).bundle)
                } catch (e: ActivityNotFoundException) {
                    Log.w(TAG, "plugin result points nowhere: $title", e)
                } catch (e: SecurityException) {
                    Log.w(TAG, "plugin result not allowed: $title", e)
                }
            },
        )
    }

    override val category = Category("plugin:${info.authority}", label)
    override val isAvailable get() = host.settings[enabled]

    // Written on the main thread, read by [query] on the search thread.
    @Volatile private var results: List<PluginResult> = emptyList()
    @Volatile private var answered = ""
    @Volatile private var asked = ""
    @Volatile private var cancel: CancellationSignal? = null
    private val ask = Runnable { fetch(asked) }

    override fun query(query: Query, out: Hits) {
        if (query.text != asked) {
            asked = query.text
            cancel?.cancel()
            host.main.removeCallbacks(ask)
            host.main.postDelayed(ask, DEBOUNCE_MS)
        }
        if (answered == query.text) out.matchAll(query, results)
    }

    private fun fetch(text: String) {
        val signal = CancellationSignal()
        cancel = signal
        val uri = Uri.Builder().scheme("content").authority(info.authority).appendPath(PATH)
            .appendQueryParameter(PARAM_QUERY, text).appendQueryParameter(PARAM_LIMIT, LIMIT.toString()).build()
        host.background.execute {
            val found = try {
                read(uri, signal)
            } catch (e: Exception) { // a plugin is someone else's code: never let it take min down
                if (!signal.isCanceled) Log.w(TAG, "plugin ${info.authority} failed", e)
                emptyList()
            }
            host.main.post {
                if (signal.isCanceled || text != asked) return@post
                results = found
                answered = text
                host.refreshSearch()
            }
        }
    }

    private fun read(uri: Uri, signal: CancellationSignal): List<PluginResult> {
        val cursor = host.context.contentResolver.query(uri, COLUMNS, null, null, null, signal) ?: return emptyList()
        return cursor.use { c ->
            val title = c.getColumnIndex(COLUMN_TITLE)
            val intent = c.getColumnIndex(COLUMN_INTENT)
            if (title < 0 || intent < 0) return emptyList()
            val out = ArrayList<PluginResult>()
            while (c.moveToNext() && out.size < LIMIT) {
                val name = c.getString(title)?.trim().orEmpty()
                val target = c.getString(intent)?.let(::safeIntent) ?: continue
                if (name.isNotEmpty()) out += PluginResult(info.authority, name, target)
            }
            out
        }
    }

    /** A plugin's intent, reduced to a plain activity launch that can't reach into min or borrow its permissions. */
    private fun safeIntent(raw: String): Intent? {
        val intent = try {
            Intent.parseUri(raw, Intent.URI_INTENT_SCHEME)
        } catch (e: Exception) {
            Log.w(TAG, "bad intent from ${info.authority}", e)
            return null
        }
        val own = host.context.packageName
        if (intent.`package` == own || intent.component?.packageName == own) return null
        intent.selector = null
        intent.flags = (intent.flags and GRANTS.inv()) or Intent.FLAG_ACTIVITY_NEW_TASK
        intent.clipData = null
        return intent
    }

    private companion object {
        const val TAG = "min/plugins"
        const val OPEN = "open"
        const val PATH = "search"
        const val PARAM_QUERY = "q"
        const val PARAM_LIMIT = "limit"
        const val COLUMN_TITLE = "title"
        const val COLUMN_INTENT = "intent"
        val COLUMNS = arrayOf(COLUMN_TITLE, COLUMN_INTENT)
        const val LIMIT = 30
        const val DEBOUNCE_MS = 120L
        const val GRANTS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
    }
}
