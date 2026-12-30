package dev.bhavyam.min.modules.files

import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Intent
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import dev.bhavyam.min.apps.LaunchOptions
import dev.bhavyam.min.core.RelativeTime
import dev.bhavyam.min.core.Share
import dev.bhavyam.min.core.Thumbnail
import dev.bhavyam.min.core.Viewer
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/** A file or folder found by name. Files open in min when it can show them (a PDF, a recording), else in the app that handles them; folders in the Files app. */
internal class FileResult(index: FileIndex, i: Int) : SearchItem {
    private val mediaId = index.ids[i]
    private val parent = index.parents[i]
    private val mime = index.mimes[i]
    private val isFolder = mediaId == FileIndex.FOLDER
    private val now = System.currentTimeMillis()

    override val title = index.names[i]
    override val id = if (isFolder) "${FOLDER_PREFIX}$parent$title" else "${FILE_PREFIX}$mediaId"
    override val detail = if (index.isRecentDownload(i, now / MS_PER_SECOND)) {
        "Downloaded · ${RelativeTime.ago(now, index.added[i] * MS_PER_SECOND)}"
    } else {
        parent.trimEnd('/').ifEmpty { STORAGE }
    }
    override val keys = arrayOf(index.keys[i])

    override val actions = listOf(
        ItemAction(OPEN, "Open", Icons.file) { context, source ->
            if (!isFolder) return@ItemAction Viewer.open(context, source, FileShare.uriOf(context, mediaId), mime ?: ANY, title, TAG)
            val document = DocumentsContract.buildDocumentUri(STORAGE_AUTHORITY, "$PRIMARY$parent$title")
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(document, DocumentsContract.Document.MIME_TYPE_DIR)
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), LaunchOptions(source).bundle)
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "nothing opens $title", e)
            }
        },
    )

    override val share = if (isFolder) null else Share.content(mime ?: ANY) { FileShare.uriOf(it, mediaId) }
    override val thumbnail = if (isFolder) null else Thumbnail.of({ ContentUris.withAppendedId(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), mediaId) }, mime)

    companion object {
        /** Ids are these plus the file's MediaStore id, or the folder's path. */
        const val FILE_PREFIX = "file:"
        const val FOLDER_PREFIX = "folder:"
        private const val OPEN = "open"
        private const val MS_PER_SECOND = 1000L
        private const val ANY = "*/*"
        private const val STORAGE = "Internal storage"
        private const val STORAGE_AUTHORITY = "com.android.externalstorage.documents"
        private const val PRIMARY = "primary:"
        private const val TAG = "min/files"
    }
}
