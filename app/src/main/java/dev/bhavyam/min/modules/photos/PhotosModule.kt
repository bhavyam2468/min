package dev.bhavyam.min.modules.photos

import android.Manifest
import android.os.Build
import android.provider.MediaStore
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

/** Recent screenshots and camera photos in search, one result per day ("Photos · Yesterday"), once allowed. */
object PhotosModule : Module {
    override val id = "photos"
    override val order = 130

    private val ENABLED = Toggle(id, "Photos", null, true)

    /** Reading images is its own permission from Android 13; before it, it came with storage. */
    private val READ = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_IMAGES
    else Manifest.permission.READ_EXTERNAL_STORAGE

    override fun install(host: ModuleHost) {
        val days = LiveSnapshot(host, READ, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, emptyList()) {
            PhotosReader.read(host.context)
        }
        host.searchProvider(object : CatalogProvider() {
            override val category = Category("photos", "Photos")
            override val isAvailable get() = host.settings[ENABLED] && days.isAllowed
            override val catalog: List<SearchItem> get() = days.value
        })
        host.onPermissionsChanged(days::refresh)
        days.refresh()
        host.settingsSection(SourcePage.Phone, Group(null, listOf(ENABLED, Permission("photos_access", "Your photos", "Find screenshots and photos by day", READ))))
    }
}
