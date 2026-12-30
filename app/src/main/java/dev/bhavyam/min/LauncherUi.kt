package dev.bhavyam.min

import android.net.Uri
import android.view.View
import dev.bhavyam.min.chat.Chat
import dev.bhavyam.min.search.SearchItem
import dev.bhavyam.min.settings.SettingItem

/** What the visible launcher exposes to code outside it (the adb command line). */
interface LauncherUi {
    val isSearchOpen: Boolean
    val isSettingsOpen: Boolean
    val isWidgetsOpen: Boolean
    val query: String

    fun openSearch(query: String)
    fun closeSearch()
    fun openSettings()
    fun closeSettings()
    fun openWidgets()
    fun closeWidgets()

    /** Do [item]'s usual action the way a tap would, launch animation included (out of [source], if there is one). */
    fun run(item: SearchItem, source: View?)

    /** Goes on with [chat], opening out of [source]; and what holding it in a list offers. */
    fun openChat(chat: Chat, source: View)
    fun heldChat(chat: Chat, source: View)

    /** Asks the user for [permission], the way that permission is given. */
    fun requestPermission(permission: String)

    /** Shows a photo whole, in min. */
    fun showPhoto(uri: Uri)

    /** Take the user to one of min's own settings (an action, like "Customise home", just runs). */
    fun showSetting(setting: SettingItem)
}
