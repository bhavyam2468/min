package dev.bhavyam.min.modules.spotify

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight HTTP transport for Spotify OAuth and Web API calls that need Bearer auth headers,
 * HTTP verbs beyond GET/POST (PUT/DELETE), and status/Retry-After inspection.
 */
internal object SpotifyNet {

    class Response(val code: Int, val body: String, val retryAfterSec: Int) {
        val isOk get() = code in 200..299
    }

    fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        contentType: String = JSON,
        timeoutMs: Int = TIMEOUT_MS,
    ): Response? {
        val connection = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (_: IOException) {
            return null
        }
        return try {
            connection.requestMethod = method
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", JSON)
            headers.forEach(connection::setRequestProperty)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", contentType)
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            } else if (method == "POST" || method == "PUT") {
                connection.setFixedLengthStreamingMode(0)
                connection.doOutput = true
                connection.outputStream.close()
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val retryAfter = connection.getHeaderField("Retry-After")?.trim()?.toIntOrNull() ?: 0
            Response(code, text, retryAfter)
        } catch (_: IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    const val JSON = "application/json"
    const val FORM = "application/x-www-form-urlencoded"
    private const val TIMEOUT_MS = 8_000
    private const val USER_AGENT = "min-launcher/0.1 (https://github.com/bhavyam2468/min)"
}
