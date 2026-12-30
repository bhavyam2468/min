package dev.bhavyam.min.modules.answers

import android.os.Handler
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors

/**
 * Whether the offline dictionary is on the phone, and the only way it gets there or leaves: the
 * user taps Download in settings, and WordNet's archive (never bundled in the app) is fetched on a
 * background thread, unpacked, and moved into [dir] in one step. [dir] therefore only ever holds a
 * complete dictionary. A download that fails keeps what arrived, and the next one resumes from it; a
 * cancelled one leaves nothing behind. State is read and changed on the main thread, [main].
 */
internal class DictionaryStore(root: File, private val main: Handler) {

    sealed interface State {
        object Missing : State
        class Downloading(val percent: Int) : State
        class Installed(val bytes: Long) : State
        object Failed : State
    }

    /** One try at installing; cancelling it makes its worker stop and its late results count for nothing. */
    private class Job {
        @Volatile var cancelled = false
    }

    val dir = File(root, "dictionary")
    private val partial = File(root, "dictionary.part")
    private val staging = File(root, "dictionary.tmp")
    private val worker = Executors.newSingleThreadExecutor()
    private val listeners = ArrayList<() -> Unit>()
    private var job: Job? = null

    var state: State = State.Missing
        private set

    val isInstalled get() = state is State.Installed

    init {
        worker.execute {
            val found = if (dir.isDirectory) State.Installed(DictionaryInstall.sizeOf(dir)) else null
            main.post { if (found != null && state === State.Missing) change(found) }
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    fun download() {
        if (state is State.Downloading || state is State.Installed) return
        val mine = Job()
        job = mine
        change(State.Downloading(0))
        worker.execute { run(mine) }
    }

    fun cancel() {
        job?.cancelled = true
        job = null
        change(State.Missing)
    }

    fun remove() {
        if (state !is State.Installed) return
        change(State.Missing)
        worker.execute { dir.deleteRecursively() }
    }

    private fun run(job: Job) {
        val result = try {
            download(job)
            install(job)
            State.Installed(DictionaryInstall.sizeOf(dir))
        } catch (_: CancellationException) {
            partial.delete()
            State.Missing
        } catch (e: IOException) {
            Log.w(TAG, "dictionary download failed", e)
            State.Failed
        } finally {
            staging.deleteRecursively()
        }
        main.post {
            if (this.job === job) {
                this.job = null
                change(result)
            }
        }
    }

    /** Fetches the archive into [partial], continuing from what is already there when the server allows it. */
    private fun download(job: Job) {
        val have = partial.length()
        val connection = Net.open(SOURCE, if (have > 0) mapOf("Range" to "bytes=$have-") else emptyMap())
        try {
            val resumed = connection.responseCode == HttpURLConnection.HTTP_PARTIAL
            if (connection.responseCode != HttpURLConnection.HTTP_OK && !resumed) {
                // The partial file does not fit the archive any more (416): start over next time.
                partial.delete()
                throw IOException("HTTP ${connection.responseCode}")
            }
            val start = if (resumed) have else 0L
            val length = connection.contentLengthLong
            val total = if (length > 0) start + length else DOWNLOAD_BYTES
            var received = start
            var shown = -1
            val buffer = ByteArray(BUFFER)
            FileOutputStream(partial, resumed).use { out ->
                connection.inputStream.use { body ->
                    while (true) {
                        if (job.cancelled) throw CancellationException()
                        val n = body.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        received += n
                        val percent = (received * 100 / total).toInt().coerceAtMost(100)
                        if (percent != shown) {
                            shown = percent
                            main.post { if (this.job === job) change(State.Downloading(percent)) }
                        }
                    }
                }
            }
            if (length > 0 && received != total) throw IOException("the download ended early at $received of $total bytes")
        } finally {
            connection.disconnect()
        }
    }

    /** Unpacks [partial] beside [dir], then swaps it in; an archive that cannot be unpacked is thrown away. */
    private fun install(job: Job) {
        try {
            staging.deleteRecursively()
            FileInputStream(partial).use { DictionaryInstall.unpack(it, staging) { job.cancelled } }
            dir.deleteRecursively()
            if (!staging.renameTo(dir)) throw IOException("cannot move the dictionary into place")
        } catch (e: IOException) {
            partial.delete()
            throw e
        }
        partial.delete()
    }

    private fun change(next: State) {
        state = next
        for (i in listeners.indices) listeners[i]()
    }

    companion object {
        /** About what Download shows before the real length is known: WordNet 3.1's archive, in bytes. */
        const val DOWNLOAD_BYTES = 16_358_468L

        private const val SOURCE = "https://wordnetcode.princeton.edu/wn3.1.dict.tar.gz"
        private const val BUFFER = 16 * 1024
        private const val TAG = "min/dictionary"
    }
}
