package dev.bhavyam.min.about

import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.settings.Action
import dev.bhavyam.min.settings.Custom
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.Section
import dev.bhavyam.min.settings.SettingsRegistry
import dev.bhavyam.min.updates.Updates

/** The settings page about min itself: its version and updates, who makes it, and how to give something back. */
object About {
    private const val SOURCE = "${Author.PROFILE}/min"

    fun page(updates: Updates, author: Author) = Section(
        "About & updates",
        Icons.info,
        listOf(
            Group(null, listOf(
                Custom("version", "", null, searchTerms = { listOf("version", "update", "new version", "about") }) { context, settings -> VersionRow(context, updates, settings) },
                SettingsRegistry.TELL_UPDATES,
            )),
            Group(null, listOf(
                Custom("author", "", null, searchTerms = { listOf("author", "who made min") }) { context, _ -> AuthorCard(context, author) },
                Action("star", "Star on GitHub", "It helps others find min") { it.openLink(SOURCE) },
            )),
        ),
    )
}
