package dev.bhavyam.min.welcome

import android.content.res.AssetManager
import dev.bhavyam.min.groups.HomeGroup
import dev.bhavyam.min.theme.DesignFile
import dev.bhavyam.min.theme.Tokens
import org.json.JSONObject

/**
 * A home to start from: its [look], and [places] for apps, each group as it stands. Whatever the phone
 * has goes in them, so what the wheel shows is what the user gets. They are design files (`assets/homes`),
 * made in min's own editor; the first stands at the top of the wheel, and the last beside it on its left.
 */
class Template(val name: String, val look: Tokens, private val places: List<HomeGroup>) {

    /** [groups]' things, in this home's places; what there is no place for is left off. */
    fun dress(groups: List<HomeGroup>): List<HomeGroup> {
        val things = groups.flatMap { it.items }.iterator()
        return places.map { place -> place.copy(items = place.items.mapNotNull { if (things.hasNext()) things.next() else null }) }.filter { it.items.isNotEmpty() }
    }

    companion object {
        private const val FOLDER = "homes"
        private const val TITLE = "title"

        fun all(assets: AssetManager): List<Template> = assets.list(FOLDER).orEmpty().sorted().mapNotNull { file ->
            val text = assets.open("$FOLDER/$file").use { it.reader().readText() }
            val design = DesignFile.read(text)?.design ?: return@mapNotNull null
            Template(JSONObject(text).getString(TITLE), design.tokens, design.groups.orEmpty())
        }
    }
}
