package dev.bhavyam.min.theme

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Handler
import dev.bhavyam.min.motion.SpringSpec
import dev.bhavyam.min.music.NowPlaying
import dev.bhavyam.min.settings.SettingItem
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.settings.SettingsStore
import org.json.JSONException
import org.json.JSONObject
import java.util.concurrent.Executor

/**
 * Syncs the launcher's look with the playing song's album art while [SettingsRegistry.MUSIC_MODE] is
 * on: applies the cover as an ephemeral [Wallpaper] override (preserving the user's [WallFx] effects
 * and never overwriting their saved wallpaper file), syncs that rendered wallpaper to the phone's
 * global home screen via [WallpaperSync], and glides the OKLCH UI palette via [ThemeStore.morphTo].
 *
 * All of that waits for home to be on screen ([isSeen]): songs changing while the phone is locked or in
 * another app touch no wallpaper, and the cover there is by then comes in once home is back.
 *
 * The user's own colours ([Palette]) stay underneath meanwhile ([ThemeStore.under]), kept across process
 * restarts, so turning Music Mode off restores their original look and wallpaper cleanly while keeping
 * any [WallFx], font, or layout edits made in Studio.
 */
class MusicLook(
    private val settings: SettingsStore,
    private val nowPlaying: NowPlaying,
    private val wallpaper: Wallpaper,
    private val wallpaperSync: WallpaperSync,
    private val theme: ThemeStore,
    private val prefs: SharedPreferences,
    private val background: Executor,
    private val main: Handler,
    private val spring: () -> SpringSpec,
) {

    /** True while Music Mode is enabled and album art drives the wallpaper and palette. */
    var isActive = false
        private set

    /** True when Music Mode is active and an album cover is currently applied. */
    val hasArt: Boolean get() = isActive && currentArt != null

    /** Whether home is on screen, arrived and all. Turning true catches up with what changed meanwhile. */
    var isSeen = false
        set(value) {
            if (field == value) return
            field = value
            if (!value) return
            syncMode()
            applyCurrentArt()
            if (isUnpushed) currentArt?.let { wallpaperSync.push(it, theme.theme) }
            isUnpushed = false
        }

    /** The cover shown isn't on the phone's own wallpaper yet: it came before home was first seen. */
    private var isUnpushed = false

    private var currentArt: Bitmap? = null
    private var artGen = 0

    /** The song whose cover shows, and that cover's colours. */
    private var shownTitle: String? = null
    private var shownColours: PhotoColours? = null
    private var adaptiveWatching = false
    private val exitMusicMode = Runnable {
        if (settings[SettingsRegistry.MUSIC_ADAPTIVE] && !nowPlaying.isPlaying && settings[SettingsRegistry.MUSIC_MODE]) {
            settings[SettingsRegistry.MUSIC_MODE] = false
        }
    }

    private val onSongChanged: () -> Unit = ::applyCurrentArt
    private val onAdaptivePlayback: () -> Unit = ::syncAdaptiveState
    private val onSettingChanged: (SettingItem) -> Unit = { item ->
        when (item) {
            SettingsRegistry.MUSIC_MODE -> if (isSeen) syncMode()
            SettingsRegistry.MUSIC_ADAPTIVE -> syncAdaptiveListener()
            else -> Unit
        }
    }

    init {
        settings.addListener(onSettingChanged)
        wallpaperSync.onUnderneath = { colours -> if (isActive) setBase(Palette.of(theme.own().withPhoto(colours, show = true))) }
        syncAdaptiveListener()
        syncMode()
        if (!isActive) wallpaperSync.recover()
    }

    private fun syncAdaptiveListener() {
        val on = settings[SettingsRegistry.MUSIC_ADAPTIVE]
        if (on == adaptiveWatching) return
        adaptiveWatching = on
        if (on) {
            nowPlaying.addListener(onAdaptivePlayback)
            syncAdaptiveState()
        } else {
            main.removeCallbacks(exitMusicMode)
            nowPlaying.removeListener(onAdaptivePlayback)
        }
    }

    private fun syncAdaptiveState() {
        if (!settings[SettingsRegistry.MUSIC_ADAPTIVE]) return
        main.removeCallbacks(exitMusicMode)
        if (nowPlaying.isPlaying) {
            if (!settings[SettingsRegistry.MUSIC_MODE]) settings[SettingsRegistry.MUSIC_MODE] = true
        } else if (settings[SettingsRegistry.MUSIC_MODE]) {
            main.postDelayed(exitMusicMode, ADAPTIVE_EXIT_DELAY_MS)
        }
    }

    /** Immediately pushes the active album-art wallpaper to the phone's global home screen. */
    fun syncWallpaperNow() {
        val art = currentArt ?: return
        if (isActive) wallpaperSync.push(art, theme.theme, immediate = true)
    }

    private fun syncMode() {
        val enabled = settings[SettingsRegistry.MUSIC_MODE]
        if (enabled == isActive) return
        if (enabled) enter() else exit()
    }

    private fun enter() {
        isActive = true
        // Min was stopped in Music Mode: the colours from before it are still the user's.
        setBase(savedBase() ?: Palette.of(theme.tokens))
        nowPlaying.addListener(onSongChanged)
        applyCurrentArt()
    }

    private fun exit() {
        isActive = false
        nowPlaying.removeListener(onSongChanged)
        artGen++
        currentArt = null
        isUnpushed = false
        shownTitle = null
        shownColours = null
        wallpaper.setOverride(null, Wallpaper.Turn.Previous)
        restoreBase()
    }

    /** The phone was turned, and the other look put on: its own colours go underneath, the cover's on top. */
    fun turned() = theme.update(dress(theme.tokens))

    /** [look], put on by the user, as Music Mode shows it: in the cover's colours, its own kept for afterwards. */
    fun dress(look: Tokens): Tokens {
        if (!isActive) return look
        setBase(Palette.of(look))
        return shownColours?.let { look.withPhoto(it, show = true) } ?: look
    }

    /** The cover and the colours it brings are shown together, so they turn as one. */
    private fun applyCurrentArt() {
        // As min starts there is no cover yet, so the first may come before home is seen; it is only drawn, not set.
        if (!isActive || !isSeen && currentArt != null) return
        val song = nowPlaying.song ?: return
        val art = song.art ?: return
        val shown = currentArt
        if (art === shown || shown != null && art.width == shown.width && art.height == shown.height && art.sameAs(shown)) return
        currentArt = art
        val gen = ++artGen
        background.execute {
            val colours = PhotoColours.of(art)
            main.post {
                if (!isActive || gen != artGen) return@post
                // Players often send a small cover first and the same one, larger, a moment later.
                val same = song.title == shownTitle && shownColours?.isLike(colours) == true
                shownTitle = song.title
                shownColours = colours
                wallpaper.setOverride(art, if (same) Wallpaper.Turn.Same else if (nowPlaying.wentBack) Wallpaper.Turn.Previous else Wallpaper.Turn.Next)
                val target = theme.tokens.withPhoto(colours, show = true)
                if (!same) theme.morphTo(target, spring(), persist = false)
                if (isSeen) wallpaperSync.push(art, theme.derive(target)) else isUnpushed = true
            }
        }
    }

    private fun setBase(base: Palette) {
        theme.under = base
        prefs.edit().putString(KEY_BASE_PALETTE, base.toJson().put(WIDE, theme.wide).toString()).apply()
    }

    /** The colours kept from before Music Mode, if they are of the look worn now. */
    private fun savedBase(): Palette? {
        val raw = prefs.getString(KEY_BASE_PALETTE, null) ?: return null
        return try {
            JSONObject(raw).takeIf { it.optBoolean(WIDE) == theme.wide }?.let { Palette.fromJson(it, Palette.of(theme.tokens)) }
        } catch (_: JSONException) {
            null
        }
    }

    private fun restoreBase() {
        prefs.edit().remove(KEY_BASE_PALETTE).apply()
        val restored = theme.own()
        theme.under = null
        theme.morphTo(restored, spring(), persist = true)
        wallpaperSync.restoreUser(theme.derive(restored))
    }

    private companion object {
        const val KEY_BASE_PALETTE = "music_base_palette"
        const val WIDE = "wide"
        const val ADAPTIVE_EXIT_DELAY_MS = 1500L
    }
}
