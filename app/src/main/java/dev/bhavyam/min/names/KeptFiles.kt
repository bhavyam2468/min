package dev.bhavyam.min.names

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileNotFoundException

/**
 * Hands a kept file (see [Names.keep]) to the app that opens or receives it, read-only, through a
 * temporary grant. Not exported: nothing can ask it for anything unless min granted that one file.
 */
class KeptFiles : ContentProvider() {

    override fun onCreate() = true

    private fun fileOf(uri: Uri): File {
        val name = uri.lastPathSegment ?: throw FileNotFoundException(uri.toString())
        val dir = File(context?.filesDir ?: throw FileNotFoundException("no context"), DIR).canonicalFile
        val file = File(dir, name).canonicalFile
        if (file.parentFile != dir || !file.exists()) throw FileNotFoundException(uri.toString())
        return file
    }

    override fun getType(uri: Uri): String? =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(uri.lastPathSegment?.substringAfterLast('.', "").orEmpty())

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != READ) throw FileNotFoundException("read-only")
        return ParcelFileDescriptor.open(fileOf(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val file = fileOf(uri)
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns, 1).apply { addRow(columns.map { if (it == OpenableColumns.SIZE) file.length() else file.name }) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0

    companion object {
        private const val READ = "r"
        private const val DIR = "kept"

        /** Writes [text] as the kept file [name], over the last one, to be handed on. Slow (disk). */
        fun write(context: Context, name: String, text: String): Uri {
            File(File(context.filesDir, DIR).apply { mkdirs() }, name).writeText(text)
            return uriOf(context, name)
        }

        fun uriOf(context: Context, file: String): Uri =
            Uri.Builder().scheme("content").authority("${context.packageName}$AUTHORITY_SUFFIX").appendPath(file).build()

        /** Must match the provider's authority in the manifest. */
        private const val AUTHORITY_SUFFIX = ".kept"
    }
}
