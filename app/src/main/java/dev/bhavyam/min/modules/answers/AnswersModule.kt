package dev.bhavyam.min.modules.answers

import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.settings.Custom
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Text
import dev.bhavyam.min.settings.Toggle
import dev.bhavyam.min.ui.chat.ChatList
import java.util.concurrent.Executors

/**
 * Answers to what was typed when the phone has none, with no command to type. Each source has its
 * own switch:
 *  - the dictionary: a single word's meanings, instantly from the offline copy once it is
 *    downloaded (nothing leaves the phone), otherwise from a free web dictionary after a short pause;
 *  - Wikipedia: the summary of what was typed, after a short pause (when no definition was found);
 *  - the AI: a short reply, written out as it streams in, when nothing on the phone matches at all
 *    and the user pauses, and whole conversations from the bar's › button — once they've added their own key (Groq's is free).
 * Asked for in words ("define mango", "who is Ada Lovelace", "ask why the sky is blue"), a source
 * answers whatever else matched ([Phrases]). Web sources only see the query in those moments, and
 * never while it is still being typed.
 */
object AnswersModule : Module {
    override val id = "answers"
    override val order = 800

    private val DICTIONARY = Toggle("dictionary", "Dictionary", null, true)
    private val WIKIPEDIA = Toggle("wikipedia", "Wikipedia", null, true)
    private val AI = Toggle("ai", "AI answers", "When nothing else matches. Send with › to chat", true)
    private val AI_KEY = Text("ai_key", "Key", "Groq gives one free", "", "Paste an API key", secret = true)
    private val AI_MODEL = Text("ai_model", "Model", null, "llama-3.1-8b-instant", "Model name")
    private val AI_ENDPOINT = Text("ai_endpoint", "Address", null, "https://api.groq.com/openai/v1", "https://…")

    private val CHATS = Custom("ai_chats", "", null) { context, settings -> ChatList(context, settings) }

    /** The one switch that stood for dictionary and Wikipedia together, before they had their own. */
    private const val COMBINED_WEB = "web_answers"

    override fun install(host: ModuleHost) {
        splitCombinedSwitch(host)
        val store = DictionaryStore(host.context.noBackupFilesDir, host.main)
        val download = Custom(
            "dictionary_download",
            "Offline dictionary",
            "Meanings without internet, and instantly (WordNet)",
            searchTerms = { listOf("download", "WordNet", "offline") },
        ) { context, settings -> DictionaryRow(context, store, settings) }
        // The web dictionary answers only while the offline one is switched on but not there to do it.
        val onlineDictionary = { host.settings[DICTIONARY] && !store.isInstalled }
        val wordnet = Wordnet(store.dir)
        val assistant = Assistant({ host.settings[AI_ENDPOINT] }, { host.settings[AI_KEY] }, { host.settings[AI_MODEL] }) { host.settings[AI] }
        host.chatModel(assistant)
        val network = Executors.newSingleThreadExecutor()
        val nothingStrong = { best: Int -> FuzzyMatcher.tier(best) < STRONG_TIER }
        val web = FetchedProvider(
            host, network, Category("web", "From the web"), WEB_PAUSE_MS,
            available = { onlineDictionary() || host.settings[WIKIPEDIA] },
            wanted = nothingStrong,
            addressed = { kindOf(it) == Phrases.Kind.DEFINE && onlineDictionary() || kindOf(it) == Phrases.Kind.WIKI && host.settings[WIKIPEDIA] },
        ) { q, _ ->
            val asked = Phrases.of(q)
            val subject = asked?.subject ?: q
            when (asked?.kind) {
                Phrases.Kind.DEFINE -> Lookups.defineOnline(subject)
                Phrases.Kind.WIKI -> Lookups.wikipedia(subject)
                else -> (if (onlineDictionary()) Lookups.defineOnline(q) else null) ?: if (host.settings[WIKIPEDIA]) Lookups.wikipedia(q) else null
            }
        }
        host.searchProvider(
            FetchedProvider(
                host, network, Category("dictionary", "Dictionary"), NO_PAUSE,
                available = { host.settings[DICTIONARY] && store.isInstalled },
                wanted = nothingStrong,
                addressed = { kindOf(it) == Phrases.Kind.DEFINE },
            ) { q, _ -> Lookups.define(wordnet, Phrases.of(q)?.takeIf { it.kind == Phrases.Kind.DEFINE }?.subject ?: q) },
        )
        host.searchProvider(web)
        host.searchProvider(
            FetchedProvider(
                host, network, Category("ai", "AI"), AI_PAUSE_MS,
                available = { host.settings[AI] && host.settings[AI_KEY].isNotEmpty() },
                wanted = { it == FuzzyMatcher.NO_MATCH },
                addressed = { kindOf(it) == Phrases.Kind.ASK },
            ) { q, live -> assistant.ask(Phrases.of(q)?.takeIf { it.kind == Phrases.Kind.ASK }?.subject ?: q, live) },
        )
        host.plugin(download)
        host.settings.addListener { if (it === DICTIONARY || it === WIKIPEDIA) web.forget() }
        host.settingsSection(
            SourcePage.Answers,
            Group(null, listOf(DICTIONARY, WIKIPEDIA)),
        )
        host.settingsSection(
            SourcePage.Ai,
            Group(null, listOf(AI)),
            Group("Your service", listOf(AI_KEY, AI_MODEL, AI_ENDPOINT)),
            Group("Chats", listOf(CHATS)),
        )
    }

    /** Someone who had switched web answers off must not find both of its halves on again. */
    private fun splitCombinedSwitch(host: ModuleHost) {
        if (!host.prefs.contains(COMBINED_WEB)) return
        if (!host.prefs.getBoolean(COMBINED_WEB, true)) {
            host.settings[DICTIONARY] = false
            host.settings[WIKIPEDIA] = false
        }
        host.prefs.edit().remove(COMBINED_WEB).apply()
    }

    private fun kindOf(text: String) = Phrases.of(text)?.kind

    private const val NO_PAUSE = 0L
    private const val WEB_PAUSE_MS = 450L
    private const val AI_PAUSE_MS = 1200L

    /** At or above this tier (words in order) the phone already has a good match: no web answer. */
    private const val STRONG_TIER = 4
}
