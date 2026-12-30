package dev.bhavyam.min.modules.answers

import dev.bhavyam.min.chat.ChatModel
import dev.bhavyam.min.chat.Message
import dev.bhavyam.min.chat.Source
import java.io.IOException
import java.net.HttpURLConnection
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The AI, with the user's own key: a short answer in search, and whole conversations. Any
 * OpenAI-compatible service works; Google's Gemini is spoken to in its own way, so it can search the
 * web and say where an answer came from. Replies are read as they are written.
 */
internal class Assistant(private val endpoint: () -> String, private val key: () -> String, private val model: () -> String, private val isOn: () -> Boolean) : ChatModel {

    override val isReady get() = isOn() && key().isNotEmpty()

    override fun reply(messages: List<Message>, onText: (String) -> Unit) = request(messages, CHAT, CHAT_TOKENS, onText)

    /** A few sentences for the search screen; null when none came or [live] says nobody is waiting. */
    fun ask(query: String, live: Live): Answer? {
        val answer = { text: String -> Answer("AI · ${model()}", query, text, null) }
        return try {
            answer(request(listOf(Message(true, query)), BRIEF, BRIEF_TOKENS) {
                if (live.isStale) throw IOException("nobody is waiting")
                live.show(answer(it))
            }.text)
        } catch (_: IOException) {
            null
        }
    }

    private fun request(messages: List<Message>, instructions: String, tokens: Int, onText: (String) -> Unit): Message {
        if (GOOGLE !in endpoint() || GEMINI !in model()) return openAi(messages, instructions, tokens, onText)
        return try {
            gemini(messages, instructions, onText, searches = true)
        } catch (_: Refused) { // this model or key may not search: it can still answer
            gemini(messages, instructions, onText, searches = false)
        }
    }

    private fun openAi(messages: List<Message>, instructions: String, tokens: Int, onText: (String) -> Unit): Message {
        val said = JSONArray().put(JSONObject().put("role", "system").put("content", instructions))
        for (m in messages) said.put(JSONObject().put("role", if (m.mine) "user" else "assistant").put("content", m.text))
        val body = JSONObject().put("model", model()).put("max_tokens", tokens).put("temperature", TEMPERATURE).put("stream", true).put("messages", said)
        val text = StringBuilder()
        read("${endpoint().trimEnd('/')}/chat/completions", mapOf("Authorization" to "Bearer ${key()}", "Accept" to "text/event-stream, application/json"), body) { o ->
            val choice = o.optJSONArray("choices")?.optJSONObject(0)
            val part = choice?.optJSONObject("delta") ?: choice?.optJSONObject("message")
            if (part != null && !part.isNull("content")) text.append(part.optString("content"))
            if (text.isNotBlank()) onText(text.trim().toString())
        }
        return finished(text, emptyList())
    }

    private fun gemini(messages: List<Message>, instructions: String, onText: (String) -> Unit, searches: Boolean): Message {
        val said = JSONArray()
        for (m in messages) said.put(JSONObject().put("role", if (m.mine) "user" else "model").put("parts", parts(m.text)))
        val body = JSONObject().put("systemInstruction", JSONObject().put("parts", parts(instructions))).put("contents", said)
        if (searches) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        val text = StringBuilder()
        val sources = LinkedHashMap<String, Source>()
        read("$GEMINI_URL/${model().removePrefix("models/")}:streamGenerateContent?alt=sse", mapOf("x-goog-api-key" to key()), body) { o ->
            val candidate = o.optJSONArray("candidates")?.optJSONObject(0)
            val parts = candidate?.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
            for (i in 0 until parts.length()) parts.optJSONObject(i)?.takeIf { !it.optBoolean("thought") }?.let { text.append(it.optString("text")) }
            val chunks = candidate?.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks") ?: JSONArray()
            for (i in 0 until chunks.length()) chunks.optJSONObject(i)?.optJSONObject("web")?.let { sources.putIfAbsent(it.optString("title"), Source(it.optString("title"), it.optString("uri"))) }
            if (text.isNotBlank()) onText(text.trim().toString())
        }
        return finished(text, sources.values.toList())
    }

    private fun parts(text: String) = JSONArray().put(JSONObject().put("text", text))

    private fun finished(text: StringBuilder, sources: List<Source>): Message {
        if (text.isBlank()) throw IOException("The AI sent nothing back")
        return Message(false, text.trim().toString(), sources)
    }

    /** Hands each JSON object of the reply to [each]: the events of a stream, or the one of a service that doesn't stream. */
    private fun read(url: String, headers: Map<String, String>, body: JSONObject, each: (JSONObject) -> Unit) {
        val connection = Net.open(url, headers, body.toString(), READ_TIMEOUT_MS)
        try {
            if (connection.responseCode !in 200..299) throw refusal(connection)
            connection.inputStream.bufferedReader().use { reader ->
                if ("event-stream" in connection.contentType.orEmpty()) payloads(reader.lineSequence()).forEach { each(JSONObject(it)) } else each(JSONObject(reader.readText()))
            }
        } catch (e: JSONException) {
            throw IOException("The AI's reply couldn't be read", e)
        } finally {
            connection.disconnect()
        }
    }

    private class Refused(message: String) : IOException(message)

    /** What the service says is wrong (a bad key, no quota, an unknown model). */
    private fun refusal(connection: HttpURLConnection): Refused {
        val raw = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        val said = try {
            JSONObject(raw).optJSONObject("error")?.optString("message")
        } catch (_: JSONException) {
            null
        }
        return Refused(said?.ifEmpty { null } ?: "The AI service answered ${connection.responseCode}")
    }

    companion object {
        /**
         * The `data:` payloads of a server-sent-events stream, in order, ending at the `[DONE]` that
         * closes it. Comments, event names and blank lines are not payloads.
         */
        fun payloads(lines: Sequence<String>): Sequence<String> =
            lines.filter { it.startsWith(DATA) }.map { it.removePrefix(DATA).trim() }.takeWhile { it != DONE }

        private const val DATA = "data:"
        private const val DONE = "[DONE]"
        private const val GOOGLE = "generativelanguage.googleapis.com"
        private const val GEMINI = "gemini"
        private const val GEMINI_URL = "https://$GOOGLE/v1beta/models"

        /** A model that thinks or searches first can be quiet for a while. */
        private const val READ_TIMEOUT_MS = 60_000
        private const val BRIEF_TOKENS = 220
        private const val CHAT_TOKENS = 2048
        private const val TEMPERATURE = 0.3
        private const val BRIEF = "You answer questions typed into a phone's search bar. Reply in plain text, at most three short sentences, no markdown."
        private const val CHAT = "You are chatting with someone on their phone. Be clear and to the point. Reply in plain text without markdown."
    }
}
