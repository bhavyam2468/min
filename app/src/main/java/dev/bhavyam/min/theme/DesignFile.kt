package dev.bhavyam.min.theme

import dev.bhavyam.min.Globals
import dev.bhavyam.min.groups.HomeGroup
import dev.bhavyam.min.groups.HomeGroups
import java.util.Base64
import org.json.JSONException
import org.json.JSONObject

/**
 * A saved design as one file to share: its look, its groups and its photo. Only apps and the phone's
 * own switches go along, never people, chats or files; and whatever a file says is held to the ranges
 * the editor itself keeps to, since it may come from anyone.
 */
object DesignFile {

    const val MIME = "application/json"
    const val NAME = "Home design.json"

    /** More than any design's file can need (bytes). */
    const val MOST_BYTES = 12 * 1024 * 1024

    private const val KIND = "min_design"
    private const val VERSION = 1
    private const val PHOTO = "photo"
    private const val GROUPS = "groups"
    private val SHAREABLE = listOf("app:", "setting:")

    /** A design read from a file, and its photo (null: it has none). */
    class Read(val design: SavedDesign, val photo: ByteArray?)

    /** Whether something shared with this [type] could be one. */
    fun mayBe(type: String?) = type != null && (type.endsWith("json") || type.endsWith("octet-stream") || type == "text/plain" || type == "*/*")

    fun write(design: SavedDesign, photo: ByteArray?): String = design.tokens.toJson()
        .put(KIND, VERSION)
        .putOpt(GROUPS, design.groups?.let { HomeGroups.toJson(shareable(it)) })
        .putOpt(PHOTO, photo?.let { Base64.getEncoder().encodeToString(it) })
        .toString()

    /** Null when [text] isn't a design. */
    fun read(text: String): Read? = try {
        val o = JSONObject(text)
        if (o.optInt(KIND) < VERSION) null else Read(
            SavedDesign(kept(Tokens.fromJson(o, Globals.DEFAULT_TOKENS)), o.optJSONArray(GROUPS)?.let(HomeGroups::fromJson)?.let(::shareable)),
            o.optString(PHOTO).takeIf { it.isNotEmpty() }?.let { Base64.getDecoder().decode(it) },
        )
    } catch (_: JSONException) {
        null
    } catch (_: IllegalArgumentException) { // the photo isn't base64
        null
    }

    private fun shareable(groups: List<HomeGroup>) =
        groups.map { g -> g.copy(items = g.items.filter { id -> SHAREABLE.any(id::startsWith) }) }.filter { it.items.isNotEmpty() }

    private fun kept(t: Tokens) = t.copy(
        hue = Tokens.mod(t.hue.coerceIn(-TURN, TURN)),
        chroma = t.chroma.coerceIn(0f, Tokens.CHROMA_MAX),
        light = t.light.coerceIn(0f, 1f),
        sat = t.sat.coerceIn(0f, 1f),
        radius = t.radius.coerceIn(0f, Tokens.RADIUS_MAX),
        padX = t.padX.coerceIn(Tokens.PAD_X_MIN, Tokens.PAD_X_MAX),
        padY = t.padY.coerceIn(Tokens.PAD_Y_MIN, Tokens.PAD_Y_MAX),
        weight = t.weight.coerceIn(Tokens.WEIGHT_MIN, Tokens.WEIGHT_MAX),
        scale = t.scale.coerceIn(Tokens.SCALE_MIN, Tokens.SCALE_MAX),
        appSize = t.appSize.coerceIn(Tokens.SIZE_MIN, Tokens.SIZE_MAX),
        clockSize = t.clockSize.coerceIn(Tokens.SIZE_MIN, Tokens.SIZE_MAX),
    )

    private const val TURN = 360f
}
