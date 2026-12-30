package dev.bhavyam.min.core

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/**
 * The few web requests modules need, done plainly: a short timeout (an answer that comes late is
 * no answer), a User-Agent that says who is asking (Wikipedia requires one), and JSON back.
 * Runs on a background thread; null on any failure, which only means "no answer".
 */
object Http {

    fun get(url: String): String? = request(url, null, emptyMap())

    fun postJson(url: String, body: JSONObject, headers: Map<String, String>): String? = request(url, body.toString(), headers)

    /** Hands [into] what is at [url] as it arrives; false when there is nothing there. Fails with an [IOException] when it stops midway. */
    fun download(url: String, into: (InputStream) -> Unit): Boolean {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = STALL_MS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (connection.responseCode !in OK) return false
            connection.inputStream.use(into)
            true
        } finally {
            connection.disconnect()
        }
    }

    private fun request(url: String, body: String?, headers: Map<String, String>): String? {
        val connection = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (_: IOException) {
            return null
        }
        return try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", JSON)
            headers.forEach(connection::setRequestProperty)
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", JSON)
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            if (connection.responseCode !in OK) null else connection.inputStream.bufferedReader().use { it.readText() }
        } catch (_: IOException) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private const val TIMEOUT_MS = 6000

    /** A download that sends nothing for this long has stopped. */
    private const val STALL_MS = 20_000
    private const val JSON = "application/json"
    private const val USER_AGENT = "min-launcher (https://github.com/bhavyam2468/min)"
    private val OK = 200..299
}
