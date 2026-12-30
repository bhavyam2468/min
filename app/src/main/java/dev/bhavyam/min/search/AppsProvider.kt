package dev.bhavyam.min.search

import dev.bhavyam.min.apps.AppIndex

/** Installed apps: always searchable, and small enough to render on the very first keystroke. */
class AppsProvider(private val index: AppIndex) : CatalogProvider() {
    override val category = Category("apps", "Apps")
    override val isAvailable get() = true
    override val isFast get() = true
    override val catalog: List<SearchItem> get() = index.apps
}
