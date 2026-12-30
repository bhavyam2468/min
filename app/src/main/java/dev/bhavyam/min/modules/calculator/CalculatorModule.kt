package dev.bhavyam.min.modules.calculator

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.Hits
import dev.bhavyam.min.search.ItemAction
import dev.bhavyam.min.search.Query
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.search.SearchKey
import dev.bhavyam.min.search.SearchProvider
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Toggle

/**
 * Answers in the search bar with no command to type: `12*7`, `15% of 80`, `5 km to miles`, `100f`.
 * When the query is clearly maths or a conversion, the answer is the top hit; Enter copies it.
 */
object CalculatorModule : Module {
    override val id = "calculator"
    override val order = 50

    /** The one answer, rewritten in place as the query changes. */
    private class Answer : SearchItem {
        override val id = "answer:calculator"
        override var title = ""
        override var detail: String? = null
        override val keys = emptyArray<SearchKey>()
        override val actions = listOf(
            ItemAction(COPY, "Copy", Icons.equals, opens = false) { context, _ ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(title, title))
            },
        )
    }

    private val ENABLED = Toggle("calculator", "Calculator and units", null, true)

    override fun install(host: ModuleHost) {
        val answer = Answer()
        host.settingsSection(SourcePage.Answers, Group(null, listOf(ENABLED)))
        host.searchProvider(object : SearchProvider {
            override val category = Category("answer", "Answer")
            override val isAvailable get() = host.settings[ENABLED]
            /** Pure arithmetic on a single item: safe to answer immediately on short queries like "2+2". */
            override val isFast get() = true

            override fun query(query: Query, out: Hits) {
                val text = query.text
                if (text.none(Char::isDigit) && text.none { it == 'π' }) return // cheap no for every name typed
                val conversion = UnitConversion.convert(text)
                if (conversion != null) {
                    answer.title = "${Expression.format(conversion.result, CONVERSION_DIGITS)} ${conversion.to.name(conversion.result)}"
                    answer.detail = "${Expression.format(conversion.value)} ${conversion.from.name(conversion.value)}"
                } else {
                    answer.title = Expression.evaluate(text)?.let(Expression::format) ?: return
                    answer.detail = text
                }
                out.add(answer, Hits.ANSWER)
            }
        })
    }

    private const val COPY = "copy"

    /** Measurements read best rounded (5 km is 3.107 miles, not 3.106855961). */
    private const val CONVERSION_DIGITS = 4
}
