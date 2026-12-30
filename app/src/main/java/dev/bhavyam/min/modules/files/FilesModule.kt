package dev.bhavyam.min.modules.files

import android.Manifest
import android.database.ContentObserver
import android.provider.MediaStore
import android.util.Log
import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchProvider
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.Permission
import dev.bhavyam.min.settings.Permissions
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Toggle

/**
 * Any file or folder, by name (never its path), once all-files access is granted. There can be a
 * hundred thousand of them, so matching runs in the background — the rest of search never waits —
 * and the best few join the results a moment later.
 */
object FilesModule : Module {
    override val id = "files"
    override val order = 400

    private val ENABLED = Toggle(id, "Files", null, true)
    private val ACCESS = Permission("files", "All files access", "Find any file or folder by its name", Manifest.permission.MANAGE_EXTERNAL_STORAGE)

    override fun install(host: ModuleHost) {
        val search = FileSearch(host)
        host.searchProvider(search)
        host.onPermissionsChanged(search::reload)
        host.settingsSection(SourcePage.Phone, Group(null, listOf(ENABLED, ACCESS)))
        search.reload()
    }

    private class FileSearch(private val host: ModuleHost) : SearchProvider {
        override val category = Category("files", "Files")
        override val isAvailable get() = host.settings[ENABLED] && allowed

        /** Cached so keystrokes never do an IPC to StorageManager. */
        @Volatile private var allowed = false
        @Volatile private var index: FileIndex? = null
        private var observing = false
        private var loading = 0

        /** The last query matched, and what it found. */
        @Volatile private var answered = ""
        @Volatile private var found: List<Pair<SearchItem, Int>> = emptyList()
        @Volatile private var asked = ""
        private var ticket = 0
        private val match = Runnable { matchInBackground(asked) }
        private val load = Runnable { load() }

        private val observer = object : ContentObserver(host.main) {
            override fun onChange(selfChange: Boolean) {
                host.main.removeCallbacks(load)
                host.main.postDelayed(load, REINDEX_DELAY_MS)
            }
        }

        override fun query(query: Query, out: Hits) {
            if (index == null || query.normalized.length < MIN_QUERY) return
            if (query.normalized == answered) {
                for ((item, score) in found) out.add(item, score)
                return
            }
            if (query.normalized != asked) {
                asked = query.normalized
                host.main.removeCallbacks(match)
                host.main.postDelayed(match, DEBOUNCE_MS)
            }
        }

        override fun find(id: String): SearchItem? {
            val files = index ?: return null
            val media = id.removePrefix(FileResult.FILE_PREFIX).takeIf { it != id }?.toLongOrNull()
            val folder = id.removePrefix(FileResult.FOLDER_PREFIX).takeIf { it != id }
            for (i in 0 until files.size) {
                val hit = if (media != null) files.ids[i] == media
                else folder != null && files.ids[i] == FileIndex.FOLDER && folder == files.parents[i] + files.names[i]
                if (hit) return FileResult(files, i)
            }
            return null
        }

        fun reload() {
            allowed = Permissions.isGranted(host.context, ACCESS.permission)
            if (!allowed) {
                index = null
                return
            }
            if (!observing) {
                try {
                    host.context.contentResolver.registerContentObserver(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), true, observer)
                    observing = true
                } catch (e: Exception) {
                    Log.w(TAG, "couldn't observe files", e)
                }
            }
            load()
        }

        private fun load() {
            val mine = ++loading
            host.background.execute {
                val loaded = try {
                    FileIndex.load(host.context)
                } catch (e: Exception) {
                    Log.w(TAG, "couldn't index files", e)
                    null
                }
                host.main.post {
                    if (mine != loading) return@post
                    index = loaded
                    answered = ""
                    host.refreshSearch()
                }
            }
        }

        /** Scores every name off the main thread, keeping only the best [KEEP]. */
        private fun matchInBackground(q: String) {
            val files = index ?: return
            val mine = ++ticket
            host.background.execute {
                val nowSeconds = System.currentTimeMillis() / MS_PER_SECOND
                val best = IntArray(KEEP)
                val scores = IntArray(KEEP)
                var n = 0
                for (i in 0 until files.size) {
                    var score = FuzzyMatcher.score(q, files.keys[i])
                    // A fresh download leads its tier: its length penalty is waived, never its tier.
                    if (score != FuzzyMatcher.NO_MATCH && files.isRecentDownload(i, nowSeconds)) score = FuzzyMatcher.tier(score) * FuzzyMatcher.TIER
                    if (score == FuzzyMatcher.NO_MATCH || (n == KEEP && score <= scores[n - 1])) continue
                    // Insert in order (newest files first on ties: the index is newest first).
                    var at = if (n < KEEP) n++ else n - 1
                    while (at > 0 && scores[at - 1] < score) {
                        scores[at] = scores[at - 1]
                        best[at] = best[at - 1]
                        at--
                    }
                    scores[at] = score
                    best[at] = i
                }
                val results = (0 until n).map { FileResult(files, best[it]) to scores[it] }
                host.main.post {
                    if (mine != ticket || q != asked) return@post
                    found = results
                    answered = q
                    host.refreshSearch()
                }
            }
        }

        private companion object {
            const val TAG = "min/files"
            const val MIN_QUERY = 2
            const val MS_PER_SECOND = 1000L
            const val KEEP = 24
            const val DEBOUNCE_MS = 90L
            const val REINDEX_DELAY_MS = 5_000L
        }
    }
}
