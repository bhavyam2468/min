package dev.bhavyam.min.modules.notifications

import android.graphics.Bitmap
import android.view.View
import dev.bhavyam.min.music.NowPlaying

/**
 * Thin delegate over core [NowPlaying] kept for [MusicView] so the music widget shares the single
 * process-wide playback state without duplicating [android.media.session.MediaSessionManager] listeners.
 */
internal class MusicSource(private val now: NowPlaying) {

    class Song(val title: String, val artist: String, val app: String, val art: Bitmap?, val length: Long, val player: String)

    private var lastSource: NowPlaying.Song? = null
    private var cached: Song? = null

    val isAllowed: Boolean get() = now.isAllowed
    val isPlaying: Boolean get() = now.isPlaying
    val hasPlayer: Boolean get() = now.hasPlayer
    val position: Long get() = now.position

    val song: Song?
        get() {
            val s = now.song ?: return null
            if (s !== lastSource) {
                lastSource = s
                cached = Song(s.title, s.artist, s.app, s.art, s.length, s.player)
            }
            return cached
        }

    fun addListener(listener: () -> Unit) = now.addListener(listener)
    fun removeListener(listener: () -> Unit) = now.removeListener(listener)
    fun watch() = now.watch()
    fun playPause() = now.playPause()
    fun next() = now.next()
    fun previous() = now.previous()
    fun seekTo(ms: Long) = now.seekTo(ms)
    fun open(source: View) = now.open(source)
}
