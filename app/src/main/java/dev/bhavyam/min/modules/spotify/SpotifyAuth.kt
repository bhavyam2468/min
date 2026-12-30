package dev.bhavyam.min.modules.spotify

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import dev.bhavyam.min.core.ModuleHost
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Internal handoff between [SpotifyCallbackActivity] and the live [SpotifyAuth] instance. */
internal object SpotifyCallbackBus {
    @Volatile var handler: ((String) -> Unit)? = null
}

/**
 * OAuth 2.0 PKCE authentication for Spotify (no client secret): opens the system browser, receives
 * the `min://spotify?code=…` callback, exchanges and encrypts tokens, and silently refreshes before
 * expiry.
 */
internal class SpotifyAuth(
    private val host: ModuleHost,
    private val clientIdProvider: () -> String,
    private val redirectUriProvider: () -> String,
) {
    private val tokens = SpotifyTokens(host.prefs)
    private val refreshLock = Any()
    private val listeners = ArrayList<() -> Unit>()

    @Volatile private var current: SpotifyTokenSet? = tokens.load()

    @Volatile var statusNote: String = ""
        private set

    val isConnected: Boolean get() = current != null
    val clientId: String get() = clientIdProvider().trim()
    val redirectUri: String get() = redirectUriProvider().trim().ifEmpty { DEFAULT_REDIRECT_URI }

    init {
        SpotifyCallbackBus.handler = ::handleCallback
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** Starts OAuth 2.0 PKCE in the system browser. */
    fun startLogin(context: Context) {
        val id = clientId
        if (id.isEmpty()) {
            setStatus("Paste your Client ID first")
            return
        }
        val verifier = generateVerifier()
        val state = generateState()
        val challenge = codeChallenge(verifier)
        tokens.savePendingPkce(verifier, state)
        val url = buildAuthorizeUrl(id, redirectUri, challenge, state)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            setStatus("Opening Spotify…")
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "no browser for Spotify login", e)
            setStatus("No browser found")
        }
    }

    /** Completes the PKCE exchange from `min://spotify?code=…`. */
    fun handleCallback(callbackUrl: String) {
        val result = parseCallbackUrl(callbackUrl)
        val pending = tokens.consumePendingPkce()
        when (result) {
            is CallbackResult.Error -> {
                setStatus(if (result.error == "access_denied") "Sign-in cancelled" else "Sign-in failed: ${result.error}")
                return
            }
            is CallbackResult.Code -> {
                if (pending == null || pending.second != result.state) {
                    setStatus("Sign-in expired, try again")
                    return
                }
                val id = clientId
                if (id.isEmpty()) {
                    setStatus("Missing Client ID")
                    return
                }
                setStatus("Finishing sign-in…")
                val redirect = redirectUri
                host.background.execute {
                    val form = encodeForm(
                        "client_id" to id,
                        "grant_type" to "authorization_code",
                        "code" to result.code,
                        "redirect_uri" to redirect,
                        "code_verifier" to pending.first,
                    )
                    val resp = SpotifyNet.request("POST", TOKEN_URL, body = form, contentType = SpotifyNet.FORM)
                    val parsed = resp?.takeIf { it.isOk }?.let { SpotifyTokenSet.parseOAuthResponse(it.body) }
                    if (parsed != null) {
                        tokens.save(parsed)
                        current = parsed
                        setStatus("")
                    } else {
                        Log.w(TAG, "token exchange failed: HTTP ${resp?.code ?: 0}")
                        setStatus("Sign-in failed (${resp?.code ?: "offline"})")
                    }
                }
            }
        }
    }

    /** Returns a non-expired access token, silently refreshing if needed. Call off the main thread. */
    fun validAccessToken(forceRefresh: Boolean = false): String? {
        val existing = current ?: return null
        if (!forceRefresh && !existing.isExpired()) return existing.accessToken
        synchronized(refreshLock) {
            val latest = current ?: return null
            if (!forceRefresh && !latest.isExpired()) return latest.accessToken
            val refresh = latest.refreshToken
            val id = clientId
            if (refresh.isEmpty() || id.isEmpty()) return null
            val form = encodeForm(
                "client_id" to id,
                "grant_type" to "refresh_token",
                "refresh_token" to refresh,
            )
            val resp = SpotifyNet.request("POST", TOKEN_URL, body = form, contentType = SpotifyNet.FORM)
                ?: return null
            if (resp.isOk) {
                val updated = SpotifyTokenSet.parseOAuthResponse(resp.body, fallbackRefresh = refresh) ?: return null
                tokens.save(updated)
                current = updated
                return updated.accessToken
            }
            if (resp.code == 400 && resp.body.contains("invalid_grant")) {
                Log.w(TAG, "Spotify refresh token revoked; signing out")
                tokens.clear()
                current = null
                setStatus("Session expired — reconnect")
            }
            return null
        }
    }

    fun disconnect() {
        synchronized(refreshLock) {
            tokens.clear()
            current = null
        }
        setStatus("")
    }

    private fun setStatus(note: String) {
        statusNote = note
        host.main.post {
            for (i in listeners.indices.reversed()) listeners[i]()
        }
    }

    sealed interface CallbackResult {
        data class Code(val code: String, val state: String) : CallbackResult
        data class Error(val error: String) : CallbackResult
    }

    companion object {
        private const val TAG = "min/spotify"
        private const val AUTHORIZE_URL = "https://accounts.spotify.com/authorize"
        private const val TOKEN_URL = "https://accounts.spotify.com/api/token"
        private const val VERIFIER_BYTES = 64
        private const val STATE_BYTES = 24

        const val DEFAULT_REDIRECT_URI = "min://spotify"
        const val SCOPES =
            "user-read-playback-state user-modify-playback-state user-read-currently-playing " +
                "user-library-read user-library-modify playlist-read-private playlist-read-collaborative " +
                "user-follow-read user-read-recently-played"

        /** Generates an RFC 7636 PKCE code verifier (86 Base64URL chars). */
        fun generateVerifier(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(VERIFIER_BYTES)
            random.nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        /** Computes the S256 PKCE code challenge: BASE64URL(SHA256(ASCII(verifier))). */
        fun codeChallenge(verifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        }

        fun generateState(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(STATE_BYTES)
            random.nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        fun buildAuthorizeUrl(
            clientId: String,
            redirectUri: String,
            challenge: String,
            state: String,
            scopes: String = SCOPES,
        ): String = "$AUTHORIZE_URL?" + encodeForm(
            "client_id" to clientId,
            "response_type" to "code",
            "redirect_uri" to redirectUri,
            "scope" to scopes,
            "code_challenge_method" to "S256",
            "code_challenge" to challenge,
            "state" to state,
        )

        /** Parses `min://spotify?code=…&state=…` or `min://spotify?error=…` without Android Uri stubs. */
        fun parseCallbackUrl(url: String): CallbackResult {
            val rawQuery = try {
                URI(url).rawQuery
            } catch (_: Exception) {
                null
            } ?: return CallbackResult.Error("invalid_callback")
            val params = LinkedHashMap<String, String>()
            for (part in rawQuery.split('&')) {
                if (part.isEmpty()) continue
                val eq = part.indexOf('=')
                val key = decode(if (eq >= 0) part.substring(0, eq) else part)
                val value = if (eq >= 0) decode(part.substring(eq + 1)) else ""
                params[key] = value
            }
            params["error"]?.takeIf { it.isNotEmpty() }?.let { return CallbackResult.Error(it) }
            val code = params["code"].orEmpty()
            val state = params["state"].orEmpty()
            if (code.isEmpty()) return CallbackResult.Error("missing_code")
            return CallbackResult.Code(code, state)
        }

        private fun encodeForm(vararg pairs: Pair<String, String>): String =
            pairs.joinToString("&") { (k, v) -> "${encode(k)}=${encode(v)}" }

        private fun encode(value: String): String =
            URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

        private fun decode(value: String): String =
            URLDecoder.decode(value, Charsets.UTF_8.name())
    }
}
