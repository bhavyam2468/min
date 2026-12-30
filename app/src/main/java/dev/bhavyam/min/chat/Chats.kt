package dev.bhavyam.min.chat

import android.os.Handler
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executor
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** One message: the user's own ([mine]) or the AI's, with the web pages it was drawn from. */
class Message(val mine: Boolean, val text: String, val sources: List<Source> = emptyList())

class Source(val title: String, val url: String)

/** Whoever answers a conversation. A module gives the app one (`ModuleHost.chatModel`). */
interface ChatModel {
    val isReady: Boolean

    /** The reply to [messages], handed to [onText] as it grows. Not for the main thread. Throws an [IOException] that says what went wrong. */
    fun reply(messages: List<Message>, onText: (String) -> Unit): Message
}

/** A conversation. Changed only on the main thread. */
class Chat(val id: String, val messages: MutableList<Message>) {
    /** The reply being written, as far as it has come ("" while waiting), or null. */
    var writing: String? = null

    /** Why the last message got no reply, or null. */
    var error: String? = null

    val title get() = messages.firstOrNull()?.text.orEmpty()
}

/** Every conversation with the AI, latest first, kept in a file of min's own that is never backed up. */
class Chats(dir: File, private val background: Executor, private val main: Handler) {

    private val file = File(dir, "chats.json")
    var model: ChatModel? = null
    val canAsk get() = model?.isReady == true
    var all: List<Chat> = read()
        private set
    private val listeners = ArrayList<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    fun begin(): Chat = Chat(UUID.randomUUID().toString(), ArrayList())

    /** Adds [text] to [chat] and asks for the reply. With no text, the last message is tried again. */
    fun send(chat: Chat, text: String?) {
        val model = model ?: return
        if (chat.writing != null) return
        if (text != null) chat.messages += Message(true, text)
        chat.error = null
        chat.writing = ""
        all = listOf(chat) + (all - chat)
        changed(save = true)
        val asked = chat.messages.toList()
        background.execute {
            var shownAt = 0L
            val done = try {
                val reply = model.reply(asked) { soFar ->
                    val now = System.currentTimeMillis()
                    if (now - shownAt >= SHOW_EVERY_MS) {
                        shownAt = now
                        main.post {
                            if (chat.writing != null) chat.writing = soFar
                            changed(save = false)
                        }
                    }
                };
                { chat.messages += reply; Unit }
            } catch (e: IOException) {
                { chat.error = e.message ?: "No connection" }
            }
            main.post {
                chat.writing = null
                done()
                changed(save = true)
            }
        }
    }

    fun delete(chat: Chat) {
        all = all - chat
        changed(save = true)
    }

    private fun changed(save: Boolean) {
        if (save) write()
        for (listener in listeners.toList()) listener()
    }

    private fun write() {
        val array = JSONArray()
        for (chat in all) {
            val messages = JSONArray()
            for (m in chat.messages) {
                val sources = JSONArray()
                for (s in m.sources) sources.put(JSONObject().put("title", s.title).put("url", s.url))
                messages.put(JSONObject().put("mine", m.mine).put("text", m.text).put("sources", sources))
            }
            array.put(JSONObject().put("id", chat.id).put("messages", messages))
        }
        try {
            file.writeText(array.toString())
        } catch (e: IOException) {
            Log.w("min/chats", "couldn't keep the chats", e)
        }
    }

    private fun read(): List<Chat> = try {
        val array = JSONArray(if (file.exists()) file.readText() else "[]")
        List(array.length()) { i ->
            val o = array.getJSONObject(i)
            val messages = o.getJSONArray("messages")
            Chat(o.getString("id"), MutableList(messages.length()) { j ->
                val m = messages.getJSONObject(j)
                val sources = m.getJSONArray("sources")
                Message(m.getBoolean("mine"), m.getString("text"), List(sources.length()) { k -> sources.getJSONObject(k).let { Source(it.getString("title"), it.getString("url")) } })
            })
        }
    } catch (_: JSONException) {
        emptyList()
    } catch (_: IOException) {
        emptyList()
    }

    private companion object {
        /** Streamed words arrive faster than the screen needs them. */
        const val SHOW_EVERY_MS = 60L
    }
}
