package dev.bhavyam.min.updates

import org.json.JSONException
import org.json.JSONObject

/** A published version of min: where its app file is, how big, and what it says is new. [sha256] is "" when GitHub gave none. */
class Release(val version: String, val news: String, val url: String, val size: Long, val sha256: String) {

    companion object {
        private const val APK = ".apk"
        private const val SHA = "sha256:"
        private const val NEWS_CHARS = 140
        private val MARKUP = Regex("""^[\s#>*•-]+|[*_`]+""")

        /** Reads GitHub's answer about the latest release; null when it isn't one, or it holds no app. */
        fun read(json: String): Release? = try {
            val o = JSONObject(json)
            val assets = o.getJSONArray("assets")
            val apk = (0 until assets.length()).map(assets::getJSONObject).firstOrNull { it.getString("name").endsWith(APK) }
            if (apk == null || o.optBoolean("draft") || o.optBoolean("prerelease")) null else Release(
                version = o.getString("tag_name").removePrefix("v"),
                news = newsOf(o.optString("body")),
                url = apk.getString("browser_download_url"),
                size = apk.optLong("size"),
                sha256 = apk.optString("digest").takeIf { it.startsWith(SHA) }?.removePrefix(SHA).orEmpty(),
            )
        } catch (_: JSONException) {
            null
        }

        /** The first thing the notes say, without their headings and markup. */
        internal fun newsOf(notes: String): String {
            val line = notes.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return ""
            val plain = line.replace(MARKUP, "").trim()
            return if (plain.length <= NEWS_CHARS) plain else plain.take(NEWS_CHARS).substringBeforeLast(' ') + "…"
        }

        /** Whether version [a] comes after [b], number by number ("1.10" after "1.9"). What isn't a number counts as 0. */
        fun isNewer(a: String, b: String): Boolean {
            val x = a.split('.').map { it.toIntOrNull() ?: 0 }
            val y = b.split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(x.size, y.size)) {
                val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
                if (d != 0) return d > 0
            }
            return false
        }
    }
}
