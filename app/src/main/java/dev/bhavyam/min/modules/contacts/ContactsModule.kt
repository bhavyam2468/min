package dev.bhavyam.min.modules.contacts

import android.Manifest
import android.provider.CallLog
import android.provider.ContactsContract
import dev.bhavyam.min.core.LiveSnapshot
import dev.bhavyam.min.core.Module
import dev.bhavyam.min.core.ModuleHost
import dev.bhavyam.min.search.CatalogProvider
import dev.bhavyam.min.search.Category
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.Group
import dev.bhavyam.min.settings.Permission
import dev.bhavyam.min.settings.SourcePage
import dev.bhavyam.min.settings.Toggle

/**
 * People in search (once allowed), each with every way to reach them and when they last called,
 * plus the numbers in the call log that are nobody's contact. Both sides load into memory and are
 * joined by phone number ([Directory]); the permissions they use are on its settings page.
 */
object ContactsModule : Module {
    override val id = "contacts"
    override val order = 100

    private val ENABLED = Toggle(id, "People", null, true)

    override fun install(host: ModuleHost) {
        val book = Book(host)
        host.searchProvider(object : CatalogProvider() {
            override val category = Category("people", "People")
            override val isAvailable get() = host.settings[ENABLED] && book.contacts.isAllowed
            override val catalog: List<SearchItem> get() = book.directory.people
        })
        host.searchProvider(object : CatalogProvider() {
            override val category = Category("recent_calls", "Recent calls")
            override val isAvailable get() = host.settings[ENABLED] && book.calls.isAllowed
            override val catalog: List<SearchItem> get() = book.directory.callers
        })
        host.onPermissionsChanged(book::refresh)
        book.refresh()
        host.settingsSection(
            SourcePage.People,
            Group(
                null,
                listOf(
                    ENABLED,
                    Permission("contacts_access", "Your contacts", "Find people and reach them on any app you share", Manifest.permission.READ_CONTACTS),
                    Permission("call_log_access", "Your call history", "Show when someone last called, and find numbers that called", Manifest.permission.READ_CALL_LOG),
                    Permission("call_access", "Calling", "Call straight away instead of opening the dialer", Manifest.permission.CALL_PHONE),
                ),
            ),
        )
    }

    /** The two things people are made of, and what they add up to. */
    private class Book(private val host: ModuleHost) {
        @Volatile
        var directory = Directory(emptyList(), emptyList())
            private set

        private var joinGeneration = 0

        val contacts = LiveSnapshot(host, Manifest.permission.READ_CONTACTS, ContactsContract.Contacts.CONTENT_URI, emptyList(), ::join) {
            ContactsReader.read(host.context)
        }
        val calls = LiveSnapshot(host, Manifest.permission.READ_CALL_LOG, CallLog.Calls.CONTENT_URI, emptyList(), ::join) {
            CallLogReader.read(host.context)
        }

        fun refresh() {
            contacts.refresh()
            calls.refresh()
        }

        private fun join() {
            val ticket = ++joinGeneration
            val c = contacts.value
            val l = calls.value
            host.background.execute {
                val built = Directory(c, l)
                host.main.post {
                    if (ticket != joinGeneration) return@post
                    directory = built
                    host.refreshSearch()
                }
            }
        }
    }
}
