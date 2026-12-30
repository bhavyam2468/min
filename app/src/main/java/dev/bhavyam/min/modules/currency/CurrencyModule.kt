package dev.bhavyam.min.modules.currency

import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchProvider
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Toggle
import java.util.Locale

/**
 * Money conversions in the search bar with no command to type: "100 usd to inr", "$20 in eur",
 * "€5" (into the phone's own currency). Rates download once a day, only when asked for (see [Rates]).
 */
object CurrencyModule : Module {
    override val id = "currency"
    override val order = 55

    private val ENABLED = Toggle(id, "Currency", "100 usd to inr", true)

    override fun install(host: ModuleHost) {
        val rates = Rates(host)
        host.searchProvider(object : SearchProvider {
            override val category = Category("currency", "Currency")
            override val isAvailable get() = host.settings[ENABLED]

            override fun query(query: Query, out: Hits) {
                val request = MoneyRequest.parse(query.normalized) ?: return
                val locale = Locale.getDefault()
                val target = request.to ?: Currencies.ofLocale(locale) ?: return
                if (target == request.from) return
                rates.refreshIfStale()
                val result = rates.convert(request.amount, request.from, target) ?: return
                out.add(MoneyItem.of(request, result, target, locale), Hits.ANSWER)
            }
        })
        host.settingsSection(SourcePage.Answers, Group(null, listOf(ENABLED)))
    }
}
