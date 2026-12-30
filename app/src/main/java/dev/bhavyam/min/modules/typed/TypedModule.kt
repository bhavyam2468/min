package dev.bhavyam.min.modules.typed

import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchProvider
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Toggle

/**
 * What was typed, recognised: a phone number to call or message, an email address to write to, a
 * link to open, a colour code to see, or a long text to keep as a note or share. Only a whole query that is clearly one of them is claimed (so
 * a name is never swallowed), and then it is the top hit with its ways open. Each kind is one item,
 * rewritten in place as the query changes.
 */
object TypedModule : Module {
    override val id = "typed"
    override val order = 40

    private val ENABLED = Toggle(id, "Numbers, links and colours", null, true)

    override fun install(host: ModuleHost) {
        val phone = PhoneNumber(host.context)
        val email = EmailAddress()
        val link = WebLink()
        val colour = ColourCode()
        val longText = LongText(host.context, host.tasks)
        host.onAppsChanged(phone::appsChanged)
        host.searchProvider(object : SearchProvider {
            override val category = Category("typed", "Typed")
            override val isAvailable get() = host.settings[ENABLED]
            /** Single-item pattern check (colour, link, number): cheap enough to run immediately. */
            override val isFast get() = true

            override fun query(query: Query, out: Hits) {
                val text = query.text
                val item: SearchItem = when {
                    colour.read(text) -> colour
                    email.read(text) -> email
                    link.read(text) -> link
                    phone.read(text) -> phone
                    longText.read(text) -> longText
                    else -> return
                }
                out.add(item, Hits.ANSWER)
            }
        })
        host.settingsSection(SourcePage.Answers, Group(null, listOf(ENABLED)))
    }
}
