package dev.bhavyam.min.modules.spotify

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.settings.Action
import dev.bhavyam.min.settings.Custom
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Text
import dev.bhavyam.min.settings.Toggle

/**
 * Spotify integration: PKCE auth with Android Keystore token encryption, always-warm App Remote
 * playback ([WarmPlayer]), offline-first synced library + debounced live universal search
 * ([SpotifyProvider]), and Settings controls.
 */
object SpotifyModule : Module {
    override val id = "spotify"
    override val order = 60

    private val CLIENT_ID = Text(
        "spotify_client_id",
        "Client ID",
        null,
        "",
        "Paste Client ID",
    )
    private val REDIRECT_URI = Text(
        "spotify_redirect_uri",
        "Redirect URI",
        null,
        SpotifyAuth.DEFAULT_REDIRECT_URI,
        SpotifyAuth.DEFAULT_REDIRECT_URI,
    )
    private val SEARCH = Toggle(
        "spotify_search",
        "Search Spotify",
        null,
        true,
    )

    override fun install(host: ModuleHost) {
        val auth = SpotifyAuth(
            host = host,
            clientIdProvider = { host.settings[CLIENT_ID] },
            redirectUriProvider = { host.settings[REDIRECT_URI] },
        )
        val api = SpotifyApi(auth)
        val library = SpotifyLibrary(host, auth, api)
        val player = WarmPlayer(
            host = host,
            auth = auth,
            api = api,
            resolveQuery = library::bestMatchUri,
            liked = library::isLiked,
            onLikeChanged = library::setLiked,
        )
        val provider = SpotifyProvider(
            host = host,
            auth = auth,
            api = api,
            library = library,
            player = player,
            enabled = { host.settings[SEARCH] },
        )

        var wasConnected = auth.isConnected
        auth.addListener {
            val nowConnected = auth.isConnected
            if (nowConnected && !wasConnected) {
                library.sync(force = true)
                player.connectInteractive()
            } else if (!nowConnected && wasConnected) {
                library.clear()
                provider.clearCache()
            }
            wasConnected = nowConnected
            host.refreshSearch()
        }

        host.registerPlayer(player)
        host.searchProvider(provider)

        if (auth.isConnected) {
            library.sync(force = false)
            player.connect()
        }

        val account = Custom(
            key = "spotify_connect",
            title = "Spotify account",
            summary = null,
            searchTerms = { listOf("spotify", "account", "connect", "login", "disconnect", "client id", "redirect") },
            holds = listOf(CLIENT_ID, REDIRECT_URI),
        ) { context, settings -> SpotifyAccount(context, auth, player, CLIENT_ID, settings) }
        val battery = Action("spotify_battery", "Keep Spotify awake", "Set its battery use to Unrestricted") {
            Launch.start(
                host.context,
                source = null,
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", WarmPlayer.SPOTIFY_PACKAGE, null)),
                "min/spotify",
            )
        }
        host.settingsSection(SourcePage.Music, Group("Spotify", listOf(account, SEARCH, battery)))
    }
}
