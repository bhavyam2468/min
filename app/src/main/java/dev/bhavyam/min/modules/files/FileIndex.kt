package dev.bhavyam.min.modules.files

import android.content.Context
import android.provider.MediaStore
import dev.bhavyam.min.search.SearchKey

/**
 * Every file and folder on shared storage, by name only — compact parallel arrays rather than an
 * object per file, so a phone with a hundred thousand files costs a few megabytes. Read in one
 * query from the system's media index (with all-files access it lists every file, not just media);
 * folders are the distinct paths those files live in. Hidden files and apps' private data are left out.
 */
internal class FileIndex private constructor(
    /** MediaStore id of each file; [FOLDER] for folders. */
    val ids: LongArray,
    val names: Array<String>,
    /** Where each one lives ("Download/Telegram/"), as the media index stores it. */
    val parents: Array<String>,
    val mimes: Array<String?>,
    val keys: Array<SearchKey>,
    /** When each file reached the phone, in seconds since 1970; 0 for folders. */
    val added: LongArray,
) {
    val size get() = ids.size

    /** Whether file [i] was downloaded within the last [RECENT_DOWNLOAD_DAYS] days (to [nowSeconds]). */
    fun isRecentDownload(i: Int, nowSeconds: Long) =
        parents[i].startsWith(DOWNLOADS) && nowSeconds - added[i] < RECENT_DOWNLOAD_DAYS * SECONDS_PER_DAY

    companion object {
        const val FOLDER = -1L
        private const val DOWNLOADS = "Download/"
        private const val RECENT_DOWNLOAD_DAYS = 14L
        private const val SECONDS_PER_DAY = 24 * 60 * 60L

        fun load(context: Context): FileIndex {
            val ids = ArrayList<Long>()
            val names = ArrayList<String>()
            val parents = ArrayList<String>()
            val mimes = ArrayList<String?>()
            val added = ArrayList<Long>()
            val folders = LinkedHashSet<String>()
            val projection = arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.RELATIVE_PATH, MediaStore.Files.FileColumns.MIME_TYPE, MediaStore.Files.FileColumns.DATE_ADDED)
            val newestFirst = "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
            context.contentResolver.query(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), projection, null, null, newestFirst)?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    val parent = c.getString(2) ?: continue
                    if (name.startsWith('.') || isHidden(parent)) continue
                    ids += c.getLong(0)
                    names += name
                    parents += parent
                    mimes += c.getString(3)
                    added += c.getLong(4)
                    var end = parent.indexOf('/')
                    while (end >= 0) {
                        folders += parent.substring(0, end + 1)
                        end = parent.indexOf('/', end + 1)
                    }
                }
            }
            for (folder in folders) {
                val trimmed = folder.trimEnd('/')
                ids += FOLDER
                names += trimmed.substringAfterLast('/')
                parents += trimmed.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                mimes += null
                added += 0L
            }
            return FileIndex(ids.toLongArray(), names.toTypedArray(), parents.toTypedArray(), mimes.toTypedArray(), Array(names.size) { SearchKey(names[it]) }, added.toLongArray())
        }

        /** Apps' private data and anything under a dot-folder. */
        private fun isHidden(parent: String) = parent.startsWith(APP_DATA) || parent.startsWith('.') || parent.contains("/.")

        private const val APP_DATA = "Android/"
    }
}
