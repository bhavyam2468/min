package dev.bhavyam.min.modules.time

import java.time.ZoneOffset

/**
 * Zone abbreviations, each taken literally as its fixed offset: "pst" is UTC−8 all year, so it
 * differs from Los Angeles in summer, which is what someone who types "pst" is asking about.
 * Where an abbreviation is shared (IST, CST, BST) the commonest meaning wins.
 */
internal object ZoneAbbreviations {

    fun find(abbreviation: String): Place? = byName[abbreviation]

    private fun at(name: String, hours: Int, minutes: Int = 0) =
        name to Place(name.uppercase(), ZoneOffset.ofHoursMinutes(hours, if (hours < 0) -minutes else minutes))

    private val byName: Map<String, Place> = mapOf(
        at("utc", 0), at("gmt", 0),
        at("pst", -8), at("pdt", -7), at("mst", -7), at("mdt", -6),
        at("cst", -6), at("cdt", -5), at("est", -5), at("edt", -4),
        at("bst", 1), at("cet", 1), at("cest", 2), at("eet", 2),
        at("ist", 5, 30), at("hkt", 8), at("jst", 9), at("kst", 9), at("aest", 10),
    )
}
