package dev.bhavyam.min.search

import java.util.Locale

/**
 * A name prepared for matching once, so per-keystroke matching never allocates:
 * the lowercased text plus the index where every word starts.
 */
class SearchKey(name: String) {
    val text: String = name.lowercase(Locale.ROOT)
    val wordStarts: IntArray = wordStartsOf(text)

    /** Whether it is spelled like [other] but for what isn't a letter or a digit ("wifi", "Wi-Fi"). */
    fun spells(other: SearchKey): Boolean {
        val a = text
        val b = other.text
        var i = 0
        var j = 0
        while (true) {
            while (i < a.length && !a[i].isLetterOrDigit()) i++
            while (j < b.length && !b[j].isLetterOrDigit()) j++
            if (i == a.length || j == b.length) return i == a.length && j == b.length
            if (a[i++] != b[j++]) return false
        }
    }

    private companion object {
        fun wordStartsOf(s: String): IntArray {
            var count = 0
            for (i in s.indices) if (isWordStart(s, i)) count++
            val starts = IntArray(count)
            var n = 0
            for (i in s.indices) if (isWordStart(s, i)) starts[n++] = i
            return starts
        }

        fun isWordStart(s: String, i: Int) =
            s[i].isLetterOrDigit() && (i == 0 || !s[i - 1].isLetterOrDigit())
    }
}
