package dev.bhavyam.min.modules.spotify

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** OAuth access + refresh token pair with wall-clock expiry. */
internal data class SpotifyTokenSet(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long,
    val scope: String = "",
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis(), skewMs: Long = EXPIRY_SKEW_MS): Boolean =
        accessToken.isBlank() || nowMs + skewMs >= expiresAtMs

    fun toJson(): String = JsonObject().apply {
        addProperty("access_token", accessToken)
        addProperty("refresh_token", refreshToken)
        addProperty("expires_at_ms", expiresAtMs)
        addProperty("scope", scope)
    }.toString()

    companion object {
        private const val EXPIRY_SKEW_MS = 60_000L

        /** Parses Spotify's `/api/token` response JSON. Keeps [fallbackRefresh] when refresh responses omit it. */
        fun parseOAuthResponse(
            json: String,
            nowMs: Long = System.currentTimeMillis(),
            fallbackRefresh: String = "",
        ): SpotifyTokenSet? {
            val obj = parseObject(json) ?: return null
            val access = obj.str("access_token")
            if (access.isEmpty()) return null
            val refresh = obj.str("refresh_token").ifEmpty { fallbackRefresh }
            val expiresIn = obj.long("expires_in").coerceAtLeast(0L)
            if (expiresIn <= 0L) return null
            val scope = obj.str("scope")
            return SpotifyTokenSet(access, refresh, nowMs + expiresIn * 1000L, scope)
        }

        /** Parses tokens stored by [toJson]. */
        fun parseStored(json: String): SpotifyTokenSet? {
            val obj = parseObject(json) ?: return null
            val access = obj.str("access_token")
            val refresh = obj.str("refresh_token")
            if (access.isEmpty() && refresh.isEmpty()) return null
            val expiresAt = obj.long("expires_at_ms")
            val scope = obj.str("scope")
            return SpotifyTokenSet(access, refresh, expiresAt, scope)
        }

        private fun parseObject(json: String): JsonObject? = try {
            JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject
        } catch (_: RuntimeException) {
            null
        }

        private fun JsonObject.str(key: String): String =
            get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()

        private fun JsonObject.long(key: String): Long = try {
            get(key)?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L
        } catch (_: RuntimeException) {
            0L
        }
    }
}

/**
 * Encrypts Spotify tokens at rest using Android Keystore (AES-256/GCM, no extra crypto library)
 * and persists transient PKCE state across process deaths during browser login.
 */
internal class SpotifyTokens(private val prefs: SharedPreferences) {

    @Synchronized
    fun load(): SpotifyTokenSet? {
        val raw = prefs.getString(KEY_TOKENS, null) ?: return null
        val plain = decrypt(raw)
        if (plain == null) {
            prefs.edit().remove(KEY_TOKENS).apply()
            return null
        }
        return SpotifyTokenSet.parseStored(plain)
    }

    @Synchronized
    fun save(tokens: SpotifyTokenSet) {
        val enc = encrypt(tokens.toJson()) ?: return
        prefs.edit().putString(KEY_TOKENS, enc).apply()
    }

    @Synchronized
    fun clear() {
        prefs.edit()
            .remove(KEY_TOKENS)
            .remove(KEY_VERIFIER)
            .remove(KEY_STATE)
            .apply()
    }

    @Synchronized
    fun savePendingPkce(verifier: String, state: String) {
        prefs.edit()
            .putString(KEY_VERIFIER, verifier)
            .putString(KEY_STATE, state)
            .apply()
    }

    @Synchronized
    fun consumePendingPkce(): Pair<String, String>? {
        val verifier = prefs.getString(KEY_VERIFIER, null)
        val state = prefs.getString(KEY_STATE, null)
        prefs.edit().remove(KEY_VERIFIER).remove(KEY_STATE).apply()
        if (verifier.isNullOrEmpty() || state.isNullOrEmpty()) return null
        return verifier to state
    }

    private fun encrypt(plain: String): String? = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = Base64.getEncoder().encodeToString(cipher.iv)
        val data = Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
        "$iv:$data"
    } catch (e: GeneralSecurityException) {
        Log.w(TAG, "couldn't encrypt Spotify tokens", e)
        null
    }

    private fun decrypt(encoded: String): String? {
        val sep = encoded.indexOf(':')
        if (sep <= 0 || sep >= encoded.length - 1) return null
        return try {
            val iv = Base64.getDecoder().decode(encoded.substring(0, sep))
            val data = Base64.getDecoder().decode(encoded.substring(sep + 1))
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            Log.w(TAG, "couldn't decrypt Spotify tokens", e)
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    companion object {
        private const val TAG = "min/spotify"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "dev.bhavyam.min.spotify.tokens"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        private const val KEY_TOKENS = "spotify_tokens_enc"
        private const val KEY_VERIFIER = "spotify_pkce_verifier"
        private const val KEY_STATE = "spotify_pkce_state"
    }
}
