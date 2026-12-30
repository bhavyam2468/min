package dev.bhavyam.min.theme

import org.json.JSONObject
import kotlin.math.roundToInt

/** One layer of what min does to the wallpaper; each has its own amount in [WallFx], and they all mix. */
enum class WallEffect(
    /** What the editor's cue says while choosing; also its key in saved looks. */
    val label: String,
) {
    Dark("Dark"),
    Blur("Blur"),
    Mono("Mono"),
    Grain("Grain"),
    Dreamy("Dreamy"),
    Tint("Tint"),
    /** Reeded glass; its amount is how many reeds ([WallFx.reeds]), its frost the blur, its colour bleed the dream. */
    Glass("Glass");

    companion object {
        /** The effect at a place in the editor's row (0 is no wallpaper, so none). */
        fun at(focus: Int) = entries.getOrNull(focus - 1)
    }
}

/** How much of each [WallEffect] the wallpaper wears, 0..1 each. All zero: the photo as it is. */
data class WallFx(
    val dark: Float = 0f,
    val blur: Float = 0f,
    val mono: Float = 0f,
    val grain: Float = 0f,
    val dreamy: Float = 0f,
    val tint: Float = 0f,
    val glass: Float = 0f,
) {
    operator fun get(e: WallEffect) = when (e) {
        WallEffect.Dark -> dark
        WallEffect.Blur -> blur
        WallEffect.Mono -> mono
        WallEffect.Grain -> grain
        WallEffect.Dreamy -> dreamy
        WallEffect.Tint -> tint
        WallEffect.Glass -> glass
    }

    fun with(e: WallEffect, v: Float): WallFx {
        val a = v.coerceIn(0f, 1f)
        return when (e) {
            WallEffect.Dark -> copy(dark = a)
            WallEffect.Blur -> copy(blur = a)
            WallEffect.Mono -> copy(mono = a)
            WallEffect.Grain -> copy(grain = a)
            WallEffect.Dreamy -> copy(dreamy = a)
            WallEffect.Tint -> copy(tint = a)
            WallEffect.Glass -> copy(glass = a)
        }
    }

    /** Whether any of it has to be drawn on the photo itself; darkness is only laid over it. */
    val needsPhoto get() = WallEffect.entries.any { it != WallEffect.Dark && get(it) > 0f }

    /** How bright a photo of [light] looks through these effects (for light or dark text on it). */
    fun lightOf(light: Float) = (light * (1f - dark * DARK_MAX) + dreamy * GLOW_LIFT).coerceIn(0f, 1f)

    fun toJson() = JSONObject().apply { for (e in WallEffect.entries) put(e.label, get(e).toDouble()) }

    companion object {
        /** Full darkness leaves this little of the photo's light. */
        const val DARK_MAX = 0.85f

        /** How much a full dreamy glow brightens the photo, as text sees it. */
        private const val GLOW_LIFT = 0.12f

        /** Reeds across the screen with the glass at full: past this many they read as noise. */
        private const val REEDS_MAX = 25

        /** Reeds across the screen for a glass amount: each step of it one more, from one (the photo whole). */
        fun reeds(glass: Float) = 1 + (glass * (REEDS_MAX - 1)).roundToInt()

        fun lerp(a: WallFx, b: WallFx, t: Float): WallFx {
            var out = b
            for (e in WallEffect.entries) out = out.with(e, a[e] + (b[e] - a[e]) * t)
            return out
        }

        fun fromJson(json: JSONObject?): WallFx {
            var fx = WallFx()
            if (json == null) return fx
            for (e in WallEffect.entries) fx = fx.with(e, json.optDouble(e.label, 0.0).toFloat())
            return fx
        }

        /** A look saved when the wallpaper had one effect at one amount, as the layers that looked like it. */
        fun fromStyle(style: String, a: Float) = when (style) {
            "Photo" -> WallFx(dark = 0.7f * a)
            "Blur" -> WallFx(blur = a)
            "Glass" -> WallFx(glass = a)
            "Matte" -> WallFx(mono = 0.25f, blur = 0.8f * a, grain = 0.4f * a)
            "Dreamy" -> WallFx(dreamy = a, blur = a)
            "Mono" -> WallFx(mono = 1f, blur = 0.6f * a)
            else -> WallFx()
        }
    }
}
