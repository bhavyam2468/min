package dev.bhavyam.min.modules.typed

import android.content.Intent
import android.net.Uri
import dev.bhavyam.min.core.CopyAction
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.core.Share
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import java.util.Locale

/** A typed link: open it, share it, or copy it. */
internal class WebLink : SearchItem {
    override val id = "typed:link"
    override var title = ""
        private set
    override val detail = "Link"
    override val keys = emptyArray<SearchKey>()

    /** What opens: the link with its scheme. */
    private var url = ""

    override val actions = listOf(
        ItemAction("open", "Open", Icons.globe) { context, source ->
            Launch.start(context, source, Intent(Intent.ACTION_VIEW, Uri.parse(url)), TAG)
        },
        Share.text { url }.action(),
        CopyAction.of { url },
    )
    override val share = Share.text { url }

    /** Whether [text] is a link; if so, this item now shows it. */
    fun read(text: String): Boolean {
        url = urlOf(text) ?: return false
        title = text
        return true
    }

    companion object {
        /**
         * The address to open if [text] is a link, else null. With http(s):// anything goes; without,
         * it must be a host and an optional path, starting with www. or ending in a common domain
         * (`.com`, `.in`, `.dev`…) — so "file.txt" or "v1.2" stay what they are.
         */
        fun urlOf(text: String): String? {
            if ('.' !in text || text.length > MAX_LENGTH || text.any(Char::isWhitespace)) return null
            val lower = text.lowercase(Locale.ROOT)
            if (lower.startsWith("https://") || lower.startsWith("http://")) return text.takeIf { it.length > lower.indexOf("//") + 2 }
            val match = SHAPE.matchEntire(lower) ?: return null
            val www = match.groupValues[1].isNotEmpty()
            return "https://$text".takeIf { www || match.groupValues[2] in DOMAINS }
        }

        private val SHAPE = Regex("(www\\.)?(?:[a-z0-9-]+\\.)+([a-z]{2,})(?::\\d{1,5})?(?:[/?#]\\S*)?")

        /** The endings people actually type; rarer ones still open when typed with www. or https://. */
        private val DOMAINS = setOf(
            "com", "org", "net", "in", "io", "dev", "app", "co", "me", "ai", "gov", "edu", "info", "xyz",
            "tv", "uk", "us", "de", "fr", "jp", "au", "ca", "gg", "so", "sh", "fm", "page", "site",
            "online", "store", "tech", "blog", "news", "link", "live", "pro", "biz", "eu", "ly",
        )
        private const val MAX_LENGTH = 2000
        private const val TAG = "min/typed"
    }
}
