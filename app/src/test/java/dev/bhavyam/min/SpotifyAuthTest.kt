package dev.bhavyam.min

import dev.bhavyam.min.modules.spotify.SpotifyAuth
import dev.bhavyam.min.modules.spotify.SpotifyTokenSet
import java.security.SecureRandom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyAuthTest {

    @Test
    fun pkceVerifierLengthAndCharset() {
        val v1 = SpotifyAuth.generateVerifier(SecureRandom())
        val v2 = SpotifyAuth.generateVerifier(SecureRandom())
        assertTrue("RFC 7636 length 43..128", v1.length in 43..128)
        assertTrue("URL-safe base64 without padding", v1.matches(Regex("^[A-Za-z0-9_-]+$")))
        assertNotEquals(v1, v2)
    }

    @Test
    fun pkceChallengeMatchesRfc7636Vector() {
        // RFC 7636 Appendix B test vector.
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expected = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        assertEquals(expected, SpotifyAuth.codeChallenge(verifier))
    }

    @Test
    fun authorizeUrlIncludesPkceAndDefaultScopes() {
        val url = SpotifyAuth.buildAuthorizeUrl(
            clientId = "abc123",
            redirectUri = SpotifyAuth.DEFAULT_REDIRECT_URI,
            challenge = "chal-xyz",
            state = "state-1",
        )
        assertTrue(url.startsWith("https://accounts.spotify.com/authorize?"))
        assertTrue(url.contains("client_id=abc123"))
        assertTrue(url.contains("response_type=code"))
        assertTrue(url.contains("redirect_uri=min%3A%2F%2Fspotify"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("code_challenge=chal-xyz"))
        assertTrue(url.contains("state=state-1"))
        assertTrue(url.contains("user-modify-playback-state"))
        assertTrue(url.contains("user-library-modify"))
    }

    @Test
    fun callbackUrlParsesCodeAndErrors() {
        val ok = SpotifyAuth.parseCallbackUrl("min://spotify?code=AQD123&state=xyz")
        assertEquals(SpotifyAuth.CallbackResult.Code("AQD123", "xyz"), ok)

        val denied = SpotifyAuth.parseCallbackUrl("min://spotify?error=access_denied&state=xyz")
        assertEquals(SpotifyAuth.CallbackResult.Error("access_denied"), denied)

        val missing = SpotifyAuth.parseCallbackUrl("min://spotify?state=xyz")
        assertEquals(SpotifyAuth.CallbackResult.Error("missing_code"), missing)
    }

    @Test
    fun tokenParsingAndRefreshFallback() {
        val now = 1_700_000_000_000L
        val initial = SpotifyTokenSet.parseOAuthResponse(
            """{"access_token":"acc1","refresh_token":"ref1","expires_in":3600,"scope":"user-library-read"}""",
            nowMs = now,
        )
        assertNotNull(initial)
        assertEquals("acc1", initial!!.accessToken)
        assertEquals("ref1", initial.refreshToken)
        assertEquals(now + 3_600_000L, initial.expiresAtMs)
        assertFalse(initial.isExpired(nowMs = now + 1_000_000L))
        assertTrue(initial.isExpired(nowMs = now + 3_550_000L))

        val refreshed = SpotifyTokenSet.parseOAuthResponse(
            """{"access_token":"acc2","expires_in":3600}""",
            nowMs = now,
            fallbackRefresh = initial.refreshToken,
        )
        assertNotNull(refreshed)
        assertEquals("acc2", refreshed!!.accessToken)
        assertEquals("ref1", refreshed.refreshToken)

        val roundTrip = SpotifyTokenSet.parseStored(refreshed.toJson())
        assertEquals(refreshed, roundTrip)

        assertNull(SpotifyTokenSet.parseOAuthResponse("""{"error":"invalid_grant"}""", nowMs = now))
        assertNull(SpotifyTokenSet.parseOAuthResponse("not json", nowMs = now))
    }
}
