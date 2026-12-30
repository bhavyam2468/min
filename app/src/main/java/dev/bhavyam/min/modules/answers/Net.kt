package dev.bhavyam.min.modules.answers

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Opens the two kinds of connection that are read as they arrive (the dictionary's download, the
 * AI's streamed reply), which the core's `Http` cannot do because it hands back a whole body. The
 * caller reads the status and the stream, and disconnects.
 */
internal object Net {

    /** A GET, or a JSON POST when [body] is given. Throws [IOException] if it cannot connect. */
    fun open(url: String, headers: Map<String, String>, body: String? = null, readTimeout: Int = TIMEOUT_MS): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = readTimeout
            headers.forEach(connection::setRequestProperty)
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
        } catch (e: IOException) {
            connection.disconnect()
            throw e
        }
        return connection
    }

    /** Long enough for a phone on a bad connection; short enough that a stalled transfer ends. */
    private const val TIMEOUT_MS = 15_000
}
