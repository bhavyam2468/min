package dev.bhavyam.min.names

import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.core.Share
import dev.bhavyam.min.core.Thumbnail
import dev.bhavyam.min.core.Viewer
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey

/**
 * Something found by the name the user gave it. It does what the named thing does: a result's own
 * actions, a link opened, a kept file opened (in min itself when min can show it).
 */
class NamedItem(val name: Names.Name) : SearchItem {

    /** For a name of a result: that result, as search last found it (null when it is gone). */
    @Volatile
    var about: SearchItem? = null

    override val id = PREFIX + name.name.lowercase()
    override val title = name.name
    override val keys = arrayOf(SearchKey(name.name))

    override val detail: String? get() = when (val t = name.target) {
        is Names.Target.Item -> about?.title
        is Names.Target.Link -> Uri.parse(t.url).host ?: t.url
        is Names.Target.Kept -> KIND.entries.firstOrNull { t.mime.startsWith(it.key) }?.value ?: FILE
    }

    private val kept = name.target as? Names.Target.Kept
    private val link = name.target as? Names.Target.Link

    private val keptUri = { c: Context -> KeptFiles.uriOf(c, kept!!.file) }

    /** One tap opens it; sharing is for holding it. */
    private val own: List<ItemAction> = when {
        kept != null -> listOf(ItemAction(OPEN, "Open", Icons.file) { c, s -> Viewer.open(c, s, keptUri(c), kept.mime, title, TAG) })
        link != null -> listOf(ItemAction(OPEN, "Open", Icons.globe) { c, s -> Launch.start(c, s, Intent(Intent.ACTION_VIEW, Uri.parse(link.url)), TAG) })
        else -> emptyList()
    }

    override val actions: List<ItemAction> get() = about?.actions ?: own

    override val isPhoto = kept?.mime?.startsWith(IMAGE) == true

    override val share: Share? = when {
        kept != null -> Share.content(kept.mime, keptUri)
        link != null -> Share.text { link.url }
        else -> null
    }
        get() = field ?: about?.share

    override val thumbnail: Thumbnail? = kept?.let { Thumbnail.of(keptUri, it.mime) }
        get() = field ?: about?.thumbnail

    companion object {
        const val PREFIX = "name:"
        private const val OPEN = "open"
        private const val FILE = "File"
        private const val IMAGE = "image/"
        private const val TAG = "min/names"
        private val KIND = mapOf("image/" to "Photo", "video/" to "Video", "audio/" to "Recording", "application/pdf" to "PDF", "text/" to "Text")
    }
}
