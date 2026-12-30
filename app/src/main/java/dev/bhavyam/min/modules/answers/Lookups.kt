package dev.bhavyam.min.modules.answers

import android.net.Uri
import dev.bhavyam.min.core.Http
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Where the definitions and Wikipedia summaries come from. Each lookup runs on a background thread
 * and returns null when it has nothing worth showing, so the next one can try.
 */
internal object Lookups {

    /** A single English word's meanings from the offline dictionary, nothing leaving the phone. */
    fun define(dictionary: Wordnet, word: String): Answer? {
        if (!WORD.matches(word)) return null
        val definition = dictionary.define(word) ?: return null
        return Answer(DICTIONARY, definition.word, definition.summary, wiktionary(word))
    }

    /** A single English word's first meaning (the free dictionary at dictionaryapi.dev), for when the offline one is not installed. */
    fun defineOnline(word: String): Answer? {
        if (!WORD.matches(word)) return null
        val raw = Http.get("$DICTIONARY_API${Uri.encode(word.lowercase())}") ?: return null
        return parse {
            val entry = JSONArray(raw).getJSONObject(0)
            val meaning = entry.getJSONArray("meanings").getJSONObject(0)
            val definition = meaning.getJSONArray("definitions").getJSONObject(0).getString("definition")
            val link = entry.optJSONArray("sourceUrls")?.optString(0)?.takeIf { it.isNotEmpty() } ?: wiktionary(word)
            Answer(DICTIONARY, entry.optString("word", word), "${meaning.optString("partOfSpeech")} · $definition".trimStart(' ', '·'), link)
        }
    }

    /** The opening of the Wikipedia article whose title best matches [query]. */
    fun wikipedia(query: String): Answer? {
        val titles = Http.get("$OPENSEARCH${Uri.encode(query)}") ?: return null
        val title = parse { JSONArray(titles).getJSONArray(1).optString(0).takeIf { it.isNotEmpty() } } ?: return null
        val raw = Http.get("$SUMMARY${Uri.encode(title.replace(' ', '_'))}") ?: return null
        return parse {
            val page = JSONObject(raw)
            val extract = page.optString("extract")
            if (page.optString("type") == DISAMBIGUATION || extract.isBlank()) return@parse null
            val link = page.optJSONObject("content_urls")?.optJSONObject("mobile")?.optString("page")
            Answer("Wikipedia", page.optString("title", title), extract, link)
        }
    }

    private inline fun <T> parse(read: () -> T?): T? = try {
        read()
    } catch (_: JSONException) {
        null
    }

    private val WORD = Regex("[A-Za-z][A-Za-z'-]{2,}")
    private fun wiktionary(word: String) = "$WIKTIONARY${Uri.encode(word.lowercase())}"

    /** Where a definition says it comes from. */
    private const val DICTIONARY = "Dictionary"
    private const val DICTIONARY_API = "https://api.dictionaryapi.dev/api/v2/entries/en/"
    private const val WIKTIONARY = "https://en.wiktionary.org/wiki/"
    private const val OPENSEARCH = "https://en.wikipedia.org/w/api.php?action=opensearch&limit=1&namespace=0&format=json&search="
    private const val SUMMARY = "https://en.wikipedia.org/api/rest_v1/page/summary/"
    private const val DISAMBIGUATION = "disambiguation"
}
