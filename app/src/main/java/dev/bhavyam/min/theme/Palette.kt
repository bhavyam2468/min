package dev.bhavyam.min.theme

import org.json.JSONObject

/** The part of a look an album cover takes over in Music Mode: the colours, and whether a photo shows. */
data class Palette(val hue: Float, val chroma: Float, val light: Float, val wallFocus: Int, val wallLight: Float) {

    /** [t] in these colours. */
    fun on(t: Tokens) = t.copy(hue = hue, chroma = chroma, light = light, wallFocus = wallFocus, wallLight = wallLight)

    fun toJson(): JSONObject = JSONObject()
        .put("hue", hue.toDouble()).put("chroma", chroma.toDouble()).put("light", light.toDouble())
        .put("wallFocus", wallFocus).put("wallLight", wallLight.toDouble())

    companion object {
        fun of(t: Tokens) = Palette(t.hue, t.chroma, t.light, t.wallFocus, t.wallLight)

        /** Anything missing is [base]'s. */
        fun fromJson(j: JSONObject, base: Palette) = Palette(
            hue = j.optDouble("hue", base.hue.toDouble()).toFloat(),
            chroma = j.optDouble("chroma", base.chroma.toDouble()).toFloat(),
            light = if (j.has("surface")) Tokens.oldLight(j.optDouble("surface").toFloat()) else j.optDouble("light", base.light.toDouble()).toFloat(),
            wallFocus = j.optInt("wallFocus", base.wallFocus),
            wallLight = j.optDouble("wallLight", base.wallLight.toDouble()).toFloat(),
        )
    }
}
