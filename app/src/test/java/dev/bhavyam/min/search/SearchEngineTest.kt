package dev.bhavyam.min.search

import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.tasks.TasksProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchEngineTest {

    private class Item(override val title: String, vararg ways: String) : SearchItem {
        override val id = "test:$title"
        override val keys = arrayOf(SearchKey(title))
        override val actions = ways.ifEmpty { arrayOf("open") }.map { ItemAction(it, it, Icons.open) { _, _ -> } }
    }

    private class Source(override val category: Category, override val catalog: List<SearchItem>) : CatalogProvider() {
        override val isAvailable get() = true
    }

    private class Offer : SearchProvider {
        val item = Item("Search the web")
        override val category = Category("search", "Search")
        override val isAvailable get() = true
        override fun query(query: Query, out: Hits) = out.offer(item)
    }

    private object Memory : Usage.Store {
        override fun load(into: Usage) = Unit
        override fun save(from: Usage) = Unit
    }

    private var now = 1_000_000_000L
    private val usage = Usage(Memory) { now }
    private val calendar = Item("Calendar")
    private val calculator = Item("Calculator")
    private val camera = Item("Camera")
    private val maps = Item("Google Maps")
    private val aarav = Item("Aarav Shah", "call", "whatsapp")
    private val apps = Source(Category("apps", "Apps"), listOf(calculator, calendar, camera, maps))
    private val people = Source(Category("people", "People"), listOf(aarav))
    private val offer = Offer()
    private val engine = SearchEngine(listOf(apps, people, offer), usage)

    private fun choose(query: String, item: SearchItem, action: Int = 0) {
        engine.search(query)
        engine.chose(item, item.actions[action])
        now += MINUTE
    }

    @Test
    fun theEmptySearchShowsWhatIsPinnedLatestNearestTheFieldAndSkipsWhatIsGone() {
        val pinned = SearchEngine(listOf(apps, people), usage, pinned = { listOf(camera.id, "test:gone", aarav.id) })
        pinned.search("")
        assertNull(pinned.top)
        assertEquals(listOf(aarav, camera), pinned.sections.single().items)
        assertTrue(SearchEngine(listOf(apps), usage).searchSnapshot("").sections.isEmpty())
    }

    @Test
    fun whatIsBeingWrittenStaysTheTopHitHoweverOftenWhatIsUnderItWasOpened() {
        val list = Item("Tasks")
        val writing = Item("buy milk")
        val tasks = object : SearchProvider {
            override val category = Category("tasks", "Tasks")
            override val isAvailable get() = true
            override fun query(query: Query, out: Hits) {
                out.add(writing, Hits.ANSWER)
                out.add(list, TasksProvider.UNDER_WRITING)
            }
        }
        val e = SearchEngine(listOf(tasks), usage)
        repeat(20) { e.used(list, list.actions[0]) }
        e.search("task buy milk")
        assertEquals(writing, e.top)
        assertEquals(listOf(list), e.sections.single().items)
    }

    @Test
    fun theBestMatchIsTheTopHitAndTheRestAreGroupedByKind() {
        engine.search("ca")
        assertEquals(camera, engine.top) // shortest prefix match wins with no history
        assertEquals(listOf(calendar, calculator), engine.sections.first().items)
        assertEquals("apps", engine.sections.first().category?.id)
    }

    @Test
    fun amongEqualsTheFirstSourceLeadsUnlessANameIsTypedInFull() {
        val sound = Item("Sound")
        val spotify = Item("Spotify")
        val e = SearchEngine(listOf(Source(Category("apps", "Apps"), listOf(spotify)), Source(Category("settings", "Settings"), listOf(sound))), usage)
        e.search("s")
        assertEquals(spotify, e.top) // the app, though the settings page's name is shorter
        val both = SearchEngine(listOf(Source(Category("apps", "Apps"), listOf(Item("Sound Recorder"))), Source(Category("settings", "Settings"), listOf(sound))), usage)
        both.search("sound")
        assertEquals(sound, both.top)
    }

    @Test
    fun whatIsHiddenIsFoundOnlyByItsWholeName() {
        val e = SearchEngine(listOf(apps), usage, rules = { SearchEngine.Rules(hidden = listOf(camera.id)) })
        e.search("came")
        assertNull(e.top)
        e.search("camera")
        assertEquals(camera, e.top)
        assertEquals(camera, e.find(camera.id)) // and stays wherever it was put
    }

    @Test
    fun whatWasChosenForAQueryRisesForThatQueryAndItsPrefixes() {
        choose("cal", calculator)
        engine.search("cal")
        assertEquals(calculator, engine.top)
        engine.search("ca")
        assertEquals(calculator, engine.top) // a shorter form remembers it too
    }

    @Test
    fun learningNeverLiftsAWorseMatchOverABetterOne() {
        repeat(5) { choose("ma", maps) } // "ma" is a word start in Google Maps
        engine.search("ma")
        assertEquals(maps, engine.top) // nothing better matches "ma"
        choose("cam", camera)
        repeat(5) { choose("ca", maps) } // Maps doesn't even match "ca"
        engine.search("cam")
        assertEquals(camera, engine.top)
    }

    @Test
    fun peopleOpenOnTheWayTheyAreUsuallyReached() {
        choose("aa", aarav, action = 1)
        choose("aa", aarav, action = 1)
        assertEquals(1, engine.defaultAction(aarav))
    }

    @Test
    fun offersStandApartAndLeadOnlyWhenNothingMatched() {
        engine.search("ca")
        assertEquals(listOf(offer.item), engine.offers)
        assertTrue(engine.sections.none { it.category?.id == "search" })
        engine.search("zzzz")
        assertEquals(offer.item, engine.top)
    }

    @Test
    fun theEmptySearchShowsNothing() {
        choose("ma", maps)
        engine.search("")
        assertNull(engine.top)
        assertTrue(engine.sections.isEmpty())
        assertTrue(engine.offers.isEmpty())
    }

    @Test
    fun typosAreDroppedWhenSomethingMatchesWell() {
        val camara = Item("Camara") // one typo away from "camera"
        val e = SearchEngine(listOf(Source(Category("apps", "Apps"), listOf(camera, camara))), usage)
        e.search("camer")
        assertEquals(camera, e.top)
        assertTrue(e.sections.isEmpty())
    }

    @Test
    fun withTyposOffATypoFindsNothing() {
        val e = SearchEngine(listOf(apps), usage, rules = { SearchEngine.Rules(typos = false) })
        engine.search("calndar")
        assertEquals(calendar, engine.top)
        e.search("calndar")
        assertNull(e.top)
    }

    @Test
    fun rowsLimitASectionAndCountTheRestAsHidden() {
        val e = SearchEngine(listOf(apps), usage, rules = { SearchEngine.Rules(rows = 1) })
        e.search("ca")
        assertEquals(listOf(calendar), e.sections.single().items)
        assertEquals(1, e.sections.single().hidden)
    }

    @Test
    fun withLearningOffAPickIsNeitherRecordedNorUsed() {
        val e = SearchEngine(listOf(apps), usage, rules = { SearchEngine.Rules(learns = false) })
        e.search("cal")
        e.chose(calculator, calculator.actions[0])
        engine.search("cal")
        assertEquals(calendar, engine.top)
        choose("cal", calculator)
        e.search("cal")
        assertEquals(calendar, e.top)
    }

    private companion object {
        const val MINUTE = 60_000L
    }

    @Test
    fun anAnswerSilencesNamesATypoAway() {
        val alarm = Item("Set alarm")
        val answers = object : SearchProvider {
            override val category = Category("alarms", "Alarms")
            override val isAvailable get() = true
            override fun query(query: Query, out: Hits) = out.add(alarm, Hits.ANSWER)
        }
        val e = SearchEngine(listOf(apps, answers), usage)
        e.search("7am") // one letter from "cam…", but clearly a time
        assertEquals(alarm, e.top)
        assertTrue(e.sections.isEmpty())
    }

    private class Said(override val title: String, words: String) : SearchItem {
        override val id = "said:$title"
        override val keys = arrayOf(SearchKey(title))
        override val mentions = SearchKey(words)
        override val actions = listOf(ItemAction("open", "open", Icons.open) { _, _ -> })
    }

    @Test
    fun whatOnlyMentionsTheQueryIsListedButNeverTheTopHit() {
        val bank = Said("Bank", "Your camera order for mango 84 is here")
        val e = SearchEngine(listOf(apps, Source(Category("messages", "Messages"), listOf(bank)), offer), usage)
        e.search("mango")
        assertEquals(offer.item, e.top)
        assertEquals(listOf(bank), e.sections.single().items)
        e.search("camera")
        assertEquals(camera, e.top)
        assertEquals(listOf(bank), e.sections.single().items)
        e.search("bank")
        assertEquals(bank, e.top)
    }

    @Test
    fun aNameTypedWithoutItsHyphenIsTypedInFull() {
        val wifi = object : SearchItem {
            override val id = "wifi"
            override val title = "Wi-Fi"
            override val keys = arrayOf(SearchKey(title), SearchKey("wifi"), SearchKey("wireless"))
            override val actions = listOf(ItemAction("open", "open", Icons.open) { _, _ -> })
        }
        val e = SearchEngine(listOf(Source(Category("people", "People"), listOf(Item("Ravi Wifi"))), Source(Category("settings", "Settings"), listOf(wifi))), usage)
        e.search("wifi")
        assertEquals(wifi, e.top)
    }

    @Test
    fun onlyTheBestKindsShowRowsUntilOneIsAskedFor() {
        val kinds = (1..5).map { Source(Category("k$it", "K$it"), listOf(Item("sam a$it"), Item("sam bb$it"))) }
        val e = SearchEngine(kinds, usage)
        e.search("sam")
        val folded = e.sections.last()
        assertEquals(5, e.sections.size)
        assertTrue(e.sections.take(3).all { it.items.isNotEmpty() })
        assertTrue(folded.items.isEmpty())
        assertEquals(2, folded.hidden)
        e.expand(folded.category!!)
        assertEquals(2, e.sections.first { it.category === folded.category }.items.size)
    }

    @Test
    fun theEmptySearchOffersHabitsThatMayBeSuggested() {
        repeat(3) { choose("ca", camera) }
        repeat(2) { choose("goo", maps) }
        choose("cale", calendar)
        val e = SearchEngine(listOf(apps), usage, rules = { SearchEngine.Rules(suggests = { it != camera.id }) })
        e.search("")
        assertEquals(listOf(maps), e.sections.single().items)
        assertNull(e.top)
    }
}
