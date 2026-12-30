package dev.bhavyam.min.modules.lyrics

import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost

/** Live synced and plain lyrics for the playing song, backed by LRCLIB and disk cache. */
object LyricsModule : Module {
    override val id = "lyrics"
    override val order = 900

    override fun install(host: ModuleHost) {
        host.registerLyrics(LyricsStore(host))
    }
}
