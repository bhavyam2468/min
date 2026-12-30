package dev.bhavyam.min.modules.files

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Hands one file at a time to the app that opens it, read-only, through a temporary grant — the
 * way Android wants files shared (a raw path would be refused). Not exported: nothing can ask it
 * for anything unless min granted that one file. Only files on shared storage can be served.
 */
class FileShare : ContentProvider() {

    override fun onCreate() = true

    override fun getType(uri: Uri): String? = row(uri) { it.getString(MIME) }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != READ) throw FileNotFoundException("read-only")
        val path = row(uri) { it.getString(PATH) } ?: throw FileNotFoundException(uri.toString())
        val file = File(path).canonicalFile
        val root = Environment.getExternalStorageDirectory().canonicalPath + File.separator
        if (!file.path.startsWith(root)) throw FileNotFoundException("outside shared storage")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    /** Name and size, which apps ask for before they show what they were given. */
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? {
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val values = row(uri) { c -> columns.map { if (it == OpenableColumns.SIZE) c.getLong(SIZE) else c.getString(NAME) } } ?: return null
        return MatrixCursor(columns, 1).apply { addRow(values) }
    }

    private fun <T> row(uri: Uri, read: (Cursor) -> T): T? {
        val id = uri.lastPathSegment?.toLongOrNull() ?: return null
        val media = ContentUris.withAppendedId(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), id)
        return context?.contentResolver?.query(media, COLUMNS, null, null, null)?.use { c -> if (c.moveToFirst()) read(c) else null }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0

    companion object {
        private const val READ = "r"

        @Suppress("DEPRECATION") // DATA is the only way to the file itself; reading it is what all-files access allows
        private val COLUMNS = arrayOf(MediaStore.Files.FileColumns.DATA, MediaStore.Files.FileColumns.MIME_TYPE, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.SIZE)
        private const val PATH = 0
        private const val MIME = 1
        private const val NAME = 2
        private const val SIZE = 3

        fun uriOf(context: Context, mediaId: Long): Uri = Uri.Builder().scheme("content")
            .authority("${context.packageName}$AUTHORITY_SUFFIX").appendPath(mediaId.toString()).build()

        /** Must match the provider's authority in the manifest. */
        private const val AUTHORITY_SUFFIX = ".files"
    }
}
