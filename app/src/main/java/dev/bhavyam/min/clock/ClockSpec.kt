package dev.bhavyam.min.clock

import kotlin.math.abs
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

/** What a clock piece shows. Each field appears at most once, except [Text]. */
enum class Field { Hour, Minute, AmPm, Weekday, Day, Month, Year, Text, Weather }

/** A piece's colour role: quieter than text, text, or the accent. */
enum class Tone { Muted, Text, Accent }

/**
 * One piece of the clock: a field in one of its [forms][ClockText.forms] (case is part of the form,
 * so it never changes what a field means), drawn at a [step] of [ClockSpec.SIZE_RAMP], [weight]
 * hundreds heavier or lighter than the clock, in a [tone]. [tight] sets it right against the piece
 * before it (no word space, as in "2:25"); [text] is what a [Field.Text] piece says, and the city of
 * a [Field.Weather] one. Separators — a
 * colon, a comma, a dot — are text pieces like any other.
 */
data class Piece(
    val field: Field,
    val form: Int = 0,
    val step: Int = ClockSpec.BASE_STEP,
    val weight: Int = 0,
    val tone: Tone = Tone.Text,
    val tight: Boolean = false,
    val text: String = "",
) {
    fun toJson(): JSONObject = JSONObject().put("f", field.name).put("form", form).put("step", step)
        .put("w", weight).put("tone", tone.name).put(TIGHT, tight).apply { if (text.isNotEmpty()) put("text", text) }

    companion object {
        fun fromJson(o: JSONObject): Piece? {
            val field = Field.entries.firstOrNull { it.name == o.optString("f") } ?: return null
            return Piece(
                field = field,
                form = o.optInt("form", 0).coerceIn(0, ClockText.forms(field) - 1),
                step = o.optInt("step", ClockSpec.BASE_STEP).coerceIn(0, ClockSpec.SIZE_RAMP.lastIndex),
                weight = o.optInt("w", 0).coerceIn(-ClockSpec.WEIGHT_STEPS, ClockSpec.WEIGHT_STEPS),
                tone = Tone.entries.firstOrNull { it.name == o.optString("tone") } ?: Tone.Text,
                tight = o.optBoolean(TIGHT, false),
                text = o.optString("text", ""),
            )
        }

        const val TIGHT = "tight"
    }
}

/**
 * The clock: lines of pieces, plus the looks shared by all of them — its own typeface ([font], −1 for
 * the apps' one), [weight], letter spacing ([tracking], an index into [TRACKING]) and line spacing
 * ([leading], an index into [LEADING]). No lines hides the clock. Its size is the `clockSize` token.
 */
data class ClockSpec(
    val lines: List<List<Piece>>,
    val font: Int = -1,
    val weight: Float = DEFAULT_WEIGHT,
    val tracking: Int = DEFAULT_TRACKING,
    val leading: Int = DEFAULT_LEADING,
) {
    val pieces get() = lines.asSequence().flatten()

    /** Fields not on the clock yet (Text is always offered: there can be several). */
    fun missing(): List<Field> = Field.entries.filter { f -> f == Field.Text || pieces.none { it.field == f } }

    fun toJson(): JSONObject = JSONObject()
        .put("lines", JSONArray().apply { lines.forEach { l -> put(JSONArray().apply { l.forEach { put(it.toJson()) } }) } })
        .put("font", font).put("weight", weight.toDouble()).put(LETTERS, TRACKING[tracking].toDouble()).put(SPACING, LEADING[leading].toDouble())

    // ---------------------------------------------------------------- edits (all return a new spec)

    fun update(line: Int, index: Int, change: (Piece) -> Piece) =
        copy(lines = lines.mapIndexed { i, l -> if (i != line) l else l.mapIndexed { j, p -> if (j == index) change(p) else p } })

    fun remove(line: Int, index: Int) =
        copy(lines = lines.mapIndexed { i, l -> if (i == line) l.filterIndexed { j, _ -> j != index } else l }.filter { it.isNotEmpty() })

    /** Puts [piece] at [index] of [line], or on a new line at [line] when [newLine]. */
    fun insert(piece: Piece, line: Int, index: Int, newLine: Boolean): ClockSpec {
        if (newLine) {
            if (lines.size >= MAX_LINES) return this
            return copy(lines = lines.toMutableList().apply { add(line.coerceIn(0, size), listOf(piece)) })
        }
        if (lines.isEmpty()) return copy(lines = listOf(listOf(piece)))
        return copy(lines = lines.mapIndexed { i, l -> if (i == line) l.toMutableList().apply { add(index.coerceIn(0, size), piece) } else l })
    }

    /** Moves a piece to a slot; slot positions are counted as if the piece were still in place. */
    fun move(fromLine: Int, fromIndex: Int, toLine: Int, toIndex: Int, newLine: Boolean): ClockSpec {
        val piece = lines.getOrNull(fromLine)?.getOrNull(fromIndex) ?: return this
        if (newLine && lines.size >= MAX_LINES && lines[fromLine].size > 1) return this
        val lineVanishes = lines[fromLine].size == 1
        var line = toLine
        var index = toIndex
        if (!newLine && toLine == fromLine && toIndex > fromIndex) index--
        if (lineVanishes && toLine > fromLine) line--
        return remove(fromLine, fromIndex).insert(piece, line, index, newLine)
    }

    companion object {
        /** Piece sizes, as multiples of the clock size. */
        val SIZE_RAMP = floatArrayOf(0.5f, 0.625f, 0.75f, 0.875f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f, 5f, 6f, 8f)
        const val BASE_STEP = 4

        /** The biggest piece is at most this many times the smallest. */
        const val MAX_RATIO = 8f

        /**
         * Letter spacing (em) and line spacing (× the line's tallest font) the edges step through: at the
         * closest, a line's digits just reach into the next one's; at the farthest there is room for two between.
         */
        val TRACKING = floatArrayOf(-0.2f, -0.17f, -0.14f, -0.12f, -0.1f, -0.08f, -0.06f, -0.04f, -0.02f, 0f, 0.02f, 0.05f, 0.1f, 0.16f, 0.24f, 0.34f, 0.46f, 0.6f)
        val LEADING = floatArrayOf(0.5f, 0.54f, 0.58f, 0.62f, 0.66f, 0.7f, 0.75f, 0.8f, 0.85f, 0.9f, 0.95f, 1.05f, 1.2f, 1.4f, 1.65f, 1.95f, 2.3f, 2.7f, 3.2f)

        /** The step whose line spacing is nearest [spacing]. */
        fun leadingOf(spacing: Float) = LEADING.indices.minBy { abs(LEADING[it] - spacing) }

        /** The step whose letter spacing is nearest [spacing]. */
        fun trackingOf(spacing: Float) = TRACKING.indices.minBy { abs(TRACKING[it] - spacing) }

        /**
         * The letter spacing a piece takes that is [share] of the clock's biggest one in size: small print
         * follows only as far as it still reads, while the big letters close up or spread out.
         */
        fun letterSpacing(tracking: Int, share: Float) = TRACKING[tracking].let { if (share >= LineGap.BIG) it else it.coerceIn(SMALL_CLOSEST, SMALL_FARTHEST) }

        private const val SMALL_CLOSEST = -0.04f
        private const val SMALL_FARTHEST = 0.24f

        private const val LETTERS = "letters"
        private const val SPACING = "spacing"

        /** Letter spacing was kept as a step of these few. */
        private const val OLD_TRACKING = "tracking"
        private val OLD_TRACKINGS = floatArrayOf(-0.04f, -0.02f, 0f, 0.02f, 0.05f, 0.1f)

        /** Line spacing was kept as a step of these few. */
        private const val OLD_LEADING = "leading"
        private val OLD_LEADINGS = floatArrayOf(0.85f, 0.95f, 1.05f, 1.2f, 1.4f)
        private val DEFAULT_TRACKING = trackingOf(0f)
        private val DEFAULT_LEADING = leadingOf(1.05f)

        const val MAX_LINES = 4
        const val WEIGHT_STEPS = 3
        const val DEFAULT_WEIGHT = 400f

        private fun sep(text: String, step: Int = BASE_STEP) = Piece(Field.Text, step = step, tight = true, text = text)

        /** "Tue, 10 November 2:25" on one line. */
        val DEFAULT = ClockSpec(
            listOf(
                listOf(
                    Piece(Field.Weekday), sep(","), Piece(Field.Day), Piece(Field.Month, form = 1),
                    Piece(Field.Hour), sep(":"), Piece(Field.Minute, tight = true),
                ),
            ),
        )

        /** Four arrangements "surprise me" picks from: all look intentional at any size. */
        private val CURATED = listOf(
            DEFAULT,
            // stacked time, small date
            ClockSpec(
                listOf(
                    listOf(Piece(Field.Hour, form = 1, step = 10, weight = -1)),
                    listOf(Piece(Field.Minute, step = 10, weight = -1)),
                    listOf(Piece(Field.Weekday, form = 1, tone = Tone.Muted), Piece(Field.Day), Piece(Field.Month, form = 1)),
                ),
                leading = leadingOf(0.7f), tracking = trackingOf(-0.02f),
            ),
            // big time, date above
            ClockSpec(
                listOf(
                    listOf(Piece(Field.Weekday, form = 3, step = 3, tone = Tone.Muted), Piece(Field.Day, step = 3, tone = Tone.Muted)),
                    listOf(Piece(Field.Hour, step = 9), sep(":", 9), Piece(Field.Minute, step = 9, tight = true)),
                ),
                leading = leadingOf(0.95f), tracking = trackingOf(-0.02f),
            ),
            // big hour, accent minutes, one line
            ClockSpec(
                listOf(listOf(Piece(Field.Hour, step = 8, weight = 2), Piece(Field.Minute, step = 8, tone = Tone.Accent, tight = true))),
                tracking = trackingOf(-0.04f),
            ),
        )

        /**
         * Clocks saved before separators were text pieces chose a glyph per gap from a short list (the
         * first was the default). That glyph becomes a text piece, and its spaces say what is tight.
         */
        private const val OLD_JOINER = "j"

        private fun joinedTheOldWay(prev: Piece, p: Piece, choice: Int): List<Piece> {
            val time = setOf(Field.Hour, Field.Minute, Field.AmPm)
            val options = when {
                prev.field == Field.Text || p.field == Field.Text -> listOf(" ", "")
                prev.field == Field.Hour && p.field == Field.Minute -> listOf(":", ".", " ", "")
                p.field == Field.AmPm -> listOf(" ", "")
                prev.field in time || p.field in time -> listOf("  ", " ", " · ")
                prev.field == Field.Weekday -> listOf(", ", " ")
                else -> listOf(" ", "/", "-", ".")
            }
            val glyph = options[choice.coerceAtLeast(0) % options.size]
            if (glyph.isBlank()) return listOf(p.copy(tight = glyph.isEmpty()))
            val small = if (prev.step < p.step) prev.step else p.step
            return listOf(
                Piece(Field.Text, step = small, tone = p.tone, tight = !glyph.startsWith(" "), text = glyph.trim()),
                p.copy(tight = !glyph.endsWith(" ")),
            )
        }

        fun random(rng: Random): ClockSpec = CURATED[rng.nextInt(CURATED.size)]

        /** Tolerant: anything missing or broken falls back to [base]. */
        fun fromJson(o: JSONObject?, base: ClockSpec): ClockSpec {
            o ?: return base
            val arr = o.optJSONArray("lines") ?: return base
            val lines = (0 until arr.length()).mapNotNull { i ->
                val l = arr.optJSONArray(i) ?: return@mapNotNull null
                val pieces = ArrayList<Piece>()
                for (j in 0 until l.length()) {
                    val o = l.optJSONObject(j) ?: continue
                    val p = Piece.fromJson(o) ?: continue
                    val prev = pieces.lastOrNull()
                    if (prev != null && o.has(OLD_JOINER) && !o.has(Piece.TIGHT)) pieces += joinedTheOldWay(prev, p, o.optInt(OLD_JOINER))
                    else pieces += p
                }
                pieces.ifEmpty { null }
            }.take(MAX_LINES)
            return ClockSpec(
                lines = lines,
                font = o.optInt("font", base.font),
                weight = o.optDouble("weight", base.weight.toDouble()).toFloat(),
                tracking = when {
                    o.has(LETTERS) -> trackingOf(o.optDouble(LETTERS).toFloat())
                    o.has(OLD_TRACKING) -> trackingOf(OLD_TRACKINGS[o.optInt(OLD_TRACKING).coerceIn(0, OLD_TRACKINGS.lastIndex)])
                    else -> base.tracking
                },
                leading = when {
                    o.has(SPACING) -> leadingOf(o.optDouble(SPACING).toFloat())
                    o.has(OLD_LEADING) -> leadingOf(OLD_LEADINGS[o.optInt(OLD_LEADING).coerceIn(0, OLD_LEADINGS.lastIndex)])
                    else -> base.leading
                },
            )
        }
    }
}
