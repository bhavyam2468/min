package dev.bhavyam.min.modules.lyrics

import dev.bhavyam.min.music.LyricLine

/**
 * Pure Kotlin LRC parser and zero-allocation line lookup.
 *
 * Supports `[mm:ss.xx]`, `[mm:ss.xxx]`, `[mm:ss.x]`, `[mm:ss]`, multiple timestamps per line,
 * metadata tag stripping, `[offset:ms]` adjustment (standard LRC: positive advances lyrics
 * earlier, negative delays them, clamped to 0), inline enhanced-LRC word tags (`<mm:ss.xx>`),
 * chronological sorting, and ignoring blank instrumental markers.
 */
internal object LrcParser {

    private val TIMESTAMP = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d+))?]""")
    private val OFFSET_TAG = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)
    private val INLINE_WORD_TIME = Regex("""<\d+:\d{1,2}(?:[.:]\d+)?>""")

    private class RawLine(val timeMs: Long, val text: String)

    fun parse(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        val text = if (raw[0] == '\uFEFF') raw.substring(1) else raw
        var offsetMs = 0L
        val rawLines = ArrayList<RawLine>()
        val times = ArrayList<Long>(4)

        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            val offsetMatch = OFFSET_TAG.matchEntire(trimmed)
            if (offsetMatch != null) {
                offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                continue
            }

            times.clear()
            var cursor = 0
            while (cursor < trimmed.length) {
                while (cursor < trimmed.length && trimmed[cursor].isWhitespace()) cursor++
                val match = TIMESTAMP.matchAt(trimmed, cursor) ?: break
                val time = parseTimestamp(match)
                if (time >= 0L) times.add(time)
                cursor = match.range.last + 1
            }

            if (times.isEmpty()) continue
            val lyric = trimmed.substring(cursor)
                .replace(INLINE_WORD_TIME, "")
                .trim()
            if (lyric.isEmpty()) continue

            for (i in 0 until times.size) {
                rawLines.add(RawLine(times[i], lyric))
            }
        }

        if (rawLines.isEmpty()) return emptyList()
        val out = ArrayList<LyricLine>(rawLines.size)
        for (i in 0 until rawLines.size) {
            val item = rawLines[i]
            val adjusted = (item.timeMs - offsetMs).coerceAtLeast(0L)
            out.add(LyricLine(adjusted, item.text))
        }
        out.sortBy { it.timeMs }
        return out
    }

    fun parsePlain(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val text = if (raw[0] == '\uFEFF') raw.substring(1) else raw
        val out = ArrayList<String>()
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isNotEmpty()) out.add(trimmed)
        }
        return out
    }

    /**
     * Zero-allocation binary search returning the active line index at [positionMs] (the greatest
     * index with `timeMs <= positionMs`), or `-1` when [lines] is empty or before the first line.
     */
    fun indexAt(lines: List<LyricLine>, positionMs: Long): Int {
        val size = lines.size
        if (size == 0 || positionMs < lines[0].timeMs) return -1
        var lo = 0
        var hi = size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (lines[mid].timeMs <= positionMs) lo = mid else hi = mid - 1
        }
        return lo
    }

    private fun parseTimestamp(match: MatchResult): Long {
        val minutes = match.groupValues[1].toLongOrNull() ?: return -1L
        val seconds = match.groupValues[2].toLongOrNull() ?: return -1L
        val frac = match.groupValues[3]
        val millis = when (frac.length) {
            0 -> 0L
            1 -> (frac.toLongOrNull() ?: return -1L) * 100L
            2 -> (frac.toLongOrNull() ?: return -1L) * 10L
            else -> frac.substring(0, 3).toLongOrNull() ?: return -1L
        }
        return minutes * 60_000L + seconds * 1_000L + millis
    }
}
