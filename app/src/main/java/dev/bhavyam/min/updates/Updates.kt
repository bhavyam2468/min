package dev.bhavyam.min.updates

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInstaller
import android.os.Handler
import android.util.Log
import dev.bhavyam.min.R
import dev.bhavyam.min.core.Http
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executor

/**
 * New versions of min, from its releases on GitHub: asks once a day whether there is one, and when the
 * user says so, downloads it straight into the system's installer. Android itself refuses anything not
 * signed with min's own key. Everything here is called on the main thread; [listeners] hear of every change.
 */
class Updates(
    private val context: Context,
    private val prefs: SharedPreferences,
    private val background: Executor,
    private val main: Handler,
) {
    sealed class State {
        /** Nothing newer is known of. */
        object Latest : State()
        object Checking : State()

        /** GitHub couldn't be reached. */
        object Unreachable : State()
        class Available(val release: Release) : State()

        /** [percent] of it is here; at 100 the system is putting it in place. */
        class Coming(val release: Release, val percent: Int) : State() {
            val words get() = if (percent < 100) "$percent%" else "Installing"
        }

        /** It couldn't be downloaded or installed. */
        class Failed(val release: Release) : State()
    }

    /** The version that is running. */
    val current: String = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    var state: State = State.Latest
        private set(value) {
            field = value
            for (i in listeners.indices) listeners[i]()
        }

    private val listeners = ArrayList<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** Asks for the latest version if a day has passed since the last time; quiet when there is no answer. */
    fun checkDaily() {
        val now = System.currentTimeMillis()
        if (state is State.Latest && isDue(prefs.getLong(CHECKED, 0L), now)) check(quiet = true)
    }

    /** Asks for the latest version now. */
    fun check(quiet: Boolean = false) {
        if (state is State.Checking || state is State.Coming) return
        if (!quiet) state = State.Checking
        background.execute {
            val answer = Http.get(context.getString(R.string.releases_url))
            val release = answer?.let(Release::read)
            main.post {
                if (answer != null) prefs.edit().putLong(CHECKED, System.currentTimeMillis()).apply()
                state = when {
                    release != null && Release.isNewer(release.version, current) -> State.Available(release)
                    answer == null && !quiet -> State.Unreachable
                    else -> State.Latest
                }
            }
        }
    }

    /** Whether home may bring up [release]: not once the user has said "later" to it. */
    fun mayTell(release: Release) = prefs.getString(LATER, null) != release.version

    fun later(release: Release) = prefs.edit().putString(LATER, release.version).apply()

    /** Downloads [release] and hands it to the system, which asks the user the first time. */
    fun install(release: Release) {
        if (state is State.Coming) return
        state = State.Coming(release, 0)
        background.execute {
            val sent = try {
                send(release)
            } catch (e: IOException) {
                Log.w(TAG, "couldn't install ${release.version}", e)
                false
            } catch (e: SecurityException) {
                Log.w(TAG, "not allowed to install ${release.version}", e)
                false
            }
            if (!sent) main.post { state = State.Failed(release) }
        }
    }

    /** The app file goes from the web into an install session as it arrives; one that isn't what GitHub described is thrown away. */
    private fun send(release: Release): Boolean {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED) // from the second time on
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            val digest = MessageDigest.getInstance("SHA-256")
            var length = 0L
            val whole = Http.download(release.url) { input ->
                session.openWrite(FILE, 0, -1).use { out ->
                    val buffer = ByteArray(BUFFER)
                    var told = 0
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        length += n
                        val percent = if (release.size > 0) (length * 100 / release.size).toInt().coerceIn(0, 99) else 0
                        if (percent > told) {
                            told = percent
                            main.post { state = State.Coming(release, percent) }
                        }
                    }
                    session.fsync(out)
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (!whole || release.sha256.isNotEmpty() && sha != release.sha256) {
                session.abandon()
                return false
            }
            main.post { state = State.Coming(release, 100) }
            val answer = Intent(context, InstallReceiver::class.java)
            session.commit(PendingIntent.getBroadcast(context, id, answer, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE).intentSender)
        }
        return true
    }

    /** The system didn't put it in place: the user said no ([refused]), or it couldn't. */
    fun notInstalled(refused: Boolean) {
        val release = (state as? State.Coming)?.release ?: return
        state = if (refused) State.Available(release) else State.Failed(release)
    }

    companion object {
        private const val TAG = "min/updates"
        private const val CHECKED = "updates_checked"
        private const val LATER = "updates_later"
        private const val FILE = "min.apk"
        private const val BUFFER = 64 * 1024
        private const val DAY_MS = 24 * 60 * 60 * 1000L

        /** Whether a day has passed since [last] (or the clock was set back). */
        internal fun isDue(last: Long, now: Long) = now - last >= DAY_MS || now < last
    }
}
