package dev.bhavyam.min.music

/**
 * Direct playback bridge (e.g., Spotify App Remote + Web API) registered by a music module.
 * When [isConnected] is true, [NowPlaying] prefers it for transport controls so playback stays warm
 * and responds immediately.
 */
interface PlayerBackend {
    val isConnected: Boolean
    fun connect()
    fun disconnect()
    fun playUri(uri: String)
    fun queueUri(uri: String)
    fun isLiked(trackId: String): Boolean

    /** The songs coming up, handed to [onFound] on the main thread; none when it can't tell. */
    fun upNext(onFound: (List<UpNext>) -> Unit)
    fun toggleLike(trackId: String, onDone: (Boolean) -> Unit)
    fun playPause()
    fun next()
    fun previous()
    fun seekTo(ms: Long)
    fun keepWarm(warm: Boolean)

    /** Listeners hear on the main thread when [isConnected] changes. */
    fun addListener(listener: () -> Unit) = Unit
    fun removeListener(listener: () -> Unit) = Unit
}
