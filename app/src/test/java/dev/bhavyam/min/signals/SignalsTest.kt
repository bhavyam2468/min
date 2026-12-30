package dev.bhavyam.min.signals

import dev.bhavyam.min.icons.Icons
import org.junit.Assert.assertEquals
import org.junit.Test

class SignalsTest {

    private val told = ArrayList<String?>()
    private val signals = Signals().apply { addListener { told += it?.id } }

    private fun signal(id: String, rank: Signal.Rank, label: String = id, news: Boolean = false) =
        Signal(id, rank, Icons.bell, label, isNews = news)

    @Test fun whatMattersMostComesFirst() {
        signals.raise(signal("charging", Signal.Rank.Charging))
        signals.raise(signal("music", Signal.Rank.Music))
        signals.raise(signal("torch", Signal.Rank.Torch))
        assertEquals(listOf("torch", "music", "charging"), signals.now.map { it.id })
        signals.drop("torch")
        assertEquals("music", signals.now.first().id)
    }

    @Test fun onlyWhatBeganIsAnnounced() {
        signals.raise(signal("charging", Signal.Rank.Charging, "80%"))
        signals.raise(signal("charging", Signal.Rank.Charging, "80%"))
        signals.raise(signal("charging", Signal.Rank.Charging, "81%"))
        assertEquals(listOf("charging", null), told)
    }

    @Test fun newsIsGoneOnceSeenAndStatesStay() {
        signals.raise(signal("torch", Signal.Rank.Torch))
        signals.raise(signal("notification", Signal.Rank.Notification, "Chat", news = true))
        signals.raise(signal("notification", Signal.Rank.Notification, "Mail", news = true))
        assertEquals(listOf("torch", "notification", "notification"), told)
        signals.seen()
        assertEquals(listOf("torch"), signals.now.map { it.id })
    }
}
