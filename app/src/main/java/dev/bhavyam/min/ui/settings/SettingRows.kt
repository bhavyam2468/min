package dev.bhavyam.min.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.haptics.Haptic
import dev.bhavyam.min.haptics.feel
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.search.SearchKey
import dev.bhavyam.min.settings.Action
import dev.bhavyam.min.settings.Choice
import dev.bhavyam.min.settings.Custom
import dev.bhavyam.min.settings.Feel
import dev.bhavyam.min.settings.Permission
import dev.bhavyam.min.settings.Permissions
import dev.bhavyam.min.settings.SettingItem
import dev.bhavyam.min.settings.SettingsHost
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.settings.Text
import dev.bhavyam.min.settings.Toggle
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.IconView
import dev.bhavyam.min.ui.common.PressDrawable
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.common.TokenButton
import dev.bhavyam.min.ui.common.style

/**
 * One row per kind of setting. A row knows how to draw its control, how to re-read its value
 * ([refresh]) and whether it matches a settings search.
 */
@SuppressLint("ViewConstructor")
sealed class SettingRow(
    context: Context,
    val item: SettingItem,
    searchContext: List<String>,
    protected val settings: SettingsStore,
) : LinearLayout(context), Themed {

    protected val title = TextView(context).apply { text = item.title }
    protected val summary = TextView(context).apply {
        text = item.summary
        visibility = if (item.summary == null) GONE else VISIBLE
    }
    protected val texts = LinearLayout(context).apply {
        orientation = VERTICAL
        addView(title)
        addView(summary)
    }
    private val keys = (listOf(item.title) + listOfNotNull(item.summary) + searchContext).map(::SearchKey)
    protected val press = PressDrawable(settings)

    init {
        gravity = Gravity.CENTER_VERTICAL
    }

    fun matches(query: String) = query.isEmpty() || keys.any { FuzzyMatcher.score(query, it) != FuzzyMatcher.NO_MATCH }

    /** Whether the row has anything to say on its page now (a search finds it all the same). */
    open val isNeeded get() = true

    /** Re-read state that may have changed elsewhere (adb, permissions, installs). */
    open fun refresh() = Unit

    override fun applyTheme(theme: Theme) {
        title.style(theme, Globals.Type.ROW)
        summary.style(theme, Globals.Type.ROW_SUMMARY, theme.muted)
        press.color = theme.pressed
        press.radius = theme.radiusInner
        minimumHeight = theme.dp(Globals.Space.ROW_MIN).toInt()
        val padX = paddingX(theme)
        val padY = theme.em(theme.tokens.padY * ROW_PAD_Y).toInt()
        setPadding(padX, padY, padX, padY)
    }

    /** Text on the left, [controls] on the right. */
    protected fun horizontal(vararg controls: View) {
        orientation = HORIZONTAL
        addView(texts, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val gap = (Globals.Space.CONTROL_GAP * resources.displayMetrics.density).toInt()
        for (c in controls) addView(c, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = gap })
    }

    class ToggleRow(context: Context, private val toggle: Toggle, keys: List<String>, settings: SettingsStore) :
        SettingRow(context, toggle, keys, settings) {
        private val switch = SwitchView(context, settings)

        init {
            horizontal(switch)
            background = press
            setOnClickListener {
                val on = !settings[toggle]
                settings[toggle] = on
                switch.setChecked(on, animate = true)
            }
            refresh()
        }

        override fun refresh() {
            if (switch.isChecked != settings[toggle]) switch.setChecked(settings[toggle], animate = isAttachedToWindow)
        }

        override fun applyTheme(theme: Theme) {
            super.applyTheme(theme)
            switch.applyTheme(theme)
        }
    }

    /** Tap to step through the options; the value sits on the right. */
    class ChoiceRow(context: Context, private val choice: Choice, keys: List<String>, settings: SettingsStore) :
        SettingRow(context, choice, keys, settings) {
        private val value = TextView(context)

        init {
            horizontal(value)
            background = press
            setOnClickListener {
                settings[choice] = (settings[choice] + 1) % choice.options.size
                refresh()
                feel(Haptic.Step)
            }
            refresh()
        }

        override fun refresh() {
            value.text = choice.options[settings[choice]]
        }

        override fun applyTheme(theme: Theme) {
            super.applyTheme(theme)
            value.style(theme, Globals.Type.ROW, theme.muted)
        }
    }

    /** The title with an on/off switch, then the tactile [HapticPicker] under it. */
    class HapticRow(context: Context, private val choice: Choice, keys: List<String>, settings: SettingsStore) :
        SettingRow(context, choice, keys + choice.options, settings) {
        private val switch = SwitchView(context, settings)
        private val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = press
            addView(texts, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            val gap = (Globals.Space.CONTROL_GAP * resources.displayMetrics.density).toInt()
            addView(switch, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = gap })
        }
        private val picker = HapticPicker(context, settings) { picked ->
            lastProfile = picked
            settings[choice] = picked
            if (!switch.isChecked) switch.setChecked(true, animate = false)
        }

        /** Remembered active profile (1..5) so switching back on restores what the user picked. */
        private var lastProfile = settings[choice].takeIf { it > 0 } ?: choice.default.coerceAtLeast(1)

        init {
            orientation = VERTICAL
            gravity = Gravity.NO_GRAVITY
            addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(picker, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (Globals.Space.CONTROL_GAP * resources.displayMetrics.density).toInt()
            })
            header.setOnClickListener {
                val current = settings[choice]
                if (current > 0) {
                    lastProfile = current
                    feel(Haptic.Off)
                    settings[choice] = 0
                    switch.setChecked(false, animate = true)
                    picker.sync(0, animate = true)
                } else {
                    settings[choice] = lastProfile
                    switch.setChecked(true, animate = true)
                    picker.sync(lastProfile, animate = true)
                }
            }
            refresh()
        }

        override fun refresh() {
            val value = settings[choice]
            if (value > 0) lastProfile = value
            val on = value > 0
            if (switch.isChecked != on) switch.setChecked(on, animate = isAttachedToWindow)
            picker.sync(value, animate = isAttachedToWindow)
        }

        override fun applyTheme(theme: Theme) {
            super.applyTheme(theme)
            switch.applyTheme(theme)
            picker.applyTheme(theme)
        }
    }

    /** The title, then the [FeelPad] under it. */
    class FeelRow(context: Context, feel: Feel, keys: List<String>, settings: SettingsStore) :
        SettingRow(context, feel, keys, settings) {
        private val pad = FeelPad(context, feel, settings)

        init {
            orientation = VERTICAL
            gravity = Gravity.NO_GRAVITY
            addView(texts, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(pad, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (Globals.Space.CONTROL_GAP * resources.displayMetrics.density).toInt()
            })
        }

        override fun refresh() = pad.refresh()

        override fun applyTheme(theme: Theme) {
            super.applyTheme(theme)
            pad.applyTheme(theme)
        }
    }

    class ActionRow(context: Context, item: Action, keys: List<String>, settings: SettingsStore, host: SettingsHost) :
        SettingRow(context, item, keys, settings) {
        private val chevron = IconView(context, Icons.chevron, Globals.Space.ICON, muted = true)

        init {
            horizontal(chevron)
            background = press
            setOnClickListener {
                feel(Haptic.Do)
                item.run(host)
            }
        }

        override fun applyTheme(theme: Theme) {
            super.applyTheme(theme)
            chevron.applyTheme(theme)
        }
    }

    class PermissionRow(context: Context, private val permission: Permission, keys: List<String>, settings: SettingsStore, host: SettingsHost) :
        SettingRow(context, permission, keys, settings) {
        private val grant = TokenButton(context, settings).apply {
            text = permission.verb
            setOnClickListener {
                feel(Haptic.Do)
                host.requestPermission(permission.permission)
            }
        }
        private val granted = TextView(context).apply { text = "Allowed" }

        override val isNeeded get() = !Permissions.isGranted(context, permission.permission)

        init {
            horizontal(grant, granted)
            refresh()
        }

        override fun refresh() {
            val ok = Permissions.isGranted(context, permission.permission)
            grant.visibility = if (ok) GONE else VISIBLE
            granted.visibility = if (ok) VISIBLE else GONE
        }

        override fun applyTheme(theme: Theme) {
            super.applyTheme(theme)
            grant.applyTheme(theme)
            granted.style(theme, Globals.Type.ROW_SUMMARY, theme.muted)
        }
    }

    /** The title, and what is typed for it right there on the same line. */
    class TextRow(context: Context, entry: Text, keys: List<String>, settings: SettingsStore) :
        SettingRow(context, entry, keys, settings) {
        private val input = TextEntry(context, entry, settings).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }

        init {
            addView(texts, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(input, LayoutParams(0, LayoutParams.MATCH_PARENT, ENTRY_SHARE))
            setOnClickListener {
                input.requestFocus()
                input.windowInsetsController?.show(WindowInsets.Type.ime())
            }
        }

        override fun refresh() = input.refresh()

        override fun applyTheme(theme: Theme) {
            super.applyTheme(theme)
            input.applyTheme(theme)
        }
    }

    /** A module's own control, under the row's title (when it has one). */
    class CustomRow(context: Context, item: Custom, keys: List<String>, settings: SettingsStore) :
        SettingRow(context, item, keys + item.searchTerms(), settings) {
        private val control = item.create(context, settings)

        init {
            orientation = VERTICAL
            if (item.title.isEmpty()) texts.visibility = GONE else addView(texts)
            addView(control.view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            refresh()
        }

        override fun refresh() = control.refresh()

        override fun applyTheme(theme: Theme) {
            super.applyTheme(theme)
            control.applyTheme(theme)
        }
    }

    companion object {
        /** What is typed gets this much of a text row, for each part of its title. */
        private const val ENTRY_SHARE = 1.6f

        private const val ROW_PAD_X = 0.7f
        private const val ROW_PAD_Y = 0.6f

        /** Horizontal text inset of a row, following the padX token. */
        fun paddingX(theme: Theme) = theme.em(theme.tokens.padX * ROW_PAD_X).toInt()
    }
}
