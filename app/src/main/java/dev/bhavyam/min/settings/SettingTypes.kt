package dev.bhavyam.min.settings

import android.content.Context
import android.view.View
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.ui.common.Themed

/**
 * The vocabulary of the settings registry. A new setting is a new value of one of these types in
 * [SettingsRegistry]; only a brand-new *kind* of control needs a row in the settings view. A [summary] says only what the title can't.
 */
sealed class SettingItem(val key: String, val title: String, val summary: String?)

class Toggle(key: String, title: String, summary: String?, val default: Boolean) : SettingItem(key, title, summary)

/** One of a few named options; tapping the row steps to the next. */
class Choice(key: String, title: String, summary: String?, val options: List<String>, val default: Int) :
    SettingItem(key, title, summary)

/**
 * How every animation feels, as one point: [pace] (0 calm … 1 snappy) and bounce (0 still …
 * 1 playful). Every spring in the app is derived from one of these. A feel that [follows] another has
 * its value until the user gives it its own.
 */
class Feel(key: String, title: String, val follows: Feel? = null) : SettingItem(key, title, null) {
    val paceKey = "${key}_pace"
    val bounceKey = "${key}_bounce"
}

/** A line of text the user types (an API key, a model name). [secret] text is never shown again once typed. */
class Text(key: String, title: String, summary: String?, val default: String, val hint: String, val secret: Boolean = false) :
    SettingItem(key, title, summary)

/** A row that does something when tapped (opens a screen, starts a flow). */
class Action(key: String, title: String, summary: String?, val run: (SettingsHost) -> Unit) :
    SettingItem(key, title, summary)

/** A runtime permission and a way to grant it ([verb] says it on the button); its row is there only while it is missing. */
class Permission(key: String, title: String, summary: String, val permission: String, val verb: String = "Allow") :
    SettingItem(key, title, summary)

/**
 * A row a module draws itself (a list to reorder, a preview…): [create] builds its control, which
 * the settings screen themes and refreshes like any other row. [searchTerms] are extra words the
 * settings search should find it by; [holds] are settings edited inside the control (adb reaches them too).
 */
class Custom(
    key: String,
    title: String,
    summary: String?,
    val searchTerms: () -> List<String> = { emptyList() },
    val holds: List<SettingItem> = emptyList(),
    val create: (Context, SettingsStore) -> SettingControl,
) : SettingItem(key, title, summary)

/** The control inside a [Custom] row. */
interface SettingControl : Themed {
    val view: View

    /** Re-read state that may have changed elsewhere. */
    fun refresh() = Unit
}

/**
 * One kind of motion (search, popups, moving blocks…): its spring at the middle of [Feel], as
 * stiffness and bounce (1 − damping ratio), and the [feel] of the moment it belongs to. One that is
 * still at the middle gains up to [play] of bounce towards the playful end. The user never tunes
 * these one by one.
 */
class MotionSetting(val stiffness: Float, val bounce: Float, val feel: Feel, val play: Float = 0f)

/** Rows drawn together on one card, with an optional caption. */
class Group(val title: String?, val items: List<SettingItem>)

/** A category of settings, shown as a page of its own (its title is also what the settings search can match); [icon] marks it on the index. */
class Section(val title: String, val icon: Icons.Icon, val groups: List<Group>)

/** Pages that belong together, on one card of the settings index under [title]. */
class Shelf(val title: String, val sections: List<Section>)

/** The page a module's settings join, with the modules like it. */
enum class SourcePage(val title: String, val icon: Icons.Icon) {
    People("People & chats", Icons.person),
    Phone("On this phone", Icons.file),
    Answers("Answers", Icons.book),
    Web("The web", Icons.globe),
    Ai("AI", Icons.chat),
    Music("Music", Icons.music),
}

/** What setting actions may ask of the screen hosting them. */
interface SettingsHost {
    fun openStudio()
    fun requestPermission(permission: String)

    /** Clear what search has learned from use. */
    fun forgetSearchHistory()

    /** Everything the user hid from search shows there again. */
    fun unhideResults()

    fun openLink(url: String)
}
