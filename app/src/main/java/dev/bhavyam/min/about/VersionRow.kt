package dev.bhavyam.min.about

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.settings.SettingControl
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.TokenButton
import dev.bhavyam.min.ui.common.style
import dev.bhavyam.min.updates.Updates
import dev.bhavyam.min.updates.Updates.State

/** Which min this is, whether there is a newer one, and the button that looks for it or puts it on. */
@SuppressLint("ViewConstructor")
internal class VersionRow(context: Context, private val updates: Updates, settings: SettingsStore) : LinearLayout(context), SettingControl {

    override val view get() = this

    private val version = TextView(context).apply { text = "min ${updates.current}" }
    private val status = TextView(context)
    private val button = TokenButton(context, settings).apply {
        setOnClickListener {
            when (val s = updates.state) {
                is State.Available -> updates.install(s.release)
                is State.Failed -> updates.install(s.release)
                else -> updates.check()
            }
        }
    }
    private val onChange = ::refresh

    /** Whether the user asked here: only then is "nothing new" worth saying. */
    private var asked = false

    init {
        gravity = Gravity.CENTER_VERTICAL
        addView(
            LinearLayout(context).apply {
                orientation = VERTICAL
                addView(version)
                addView(status)
            },
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f),
        )
        addView(button)
    }

    override fun refresh() {
        val s = updates.state
        if (s is State.Checking) asked = true
        status.text = when (s) {
            State.Latest -> if (asked) "This is the latest version" else ""
            State.Checking -> "Looking for a new version"
            State.Unreachable -> "Couldn't reach GitHub"
            is State.Available -> listOf("Version ${s.release.version} is here.", s.release.news).filter { it.isNotEmpty() }.joinToString(" ")
            is State.Coming -> if (s.percent < 100) "Downloading, ${s.words}" else s.words
            is State.Failed -> "Version ${s.release.version} couldn't be installed"
        }
        status.visibility = if (status.text.isEmpty()) GONE else VISIBLE
        button.text = when (s) {
            is State.Available -> "Update"
            is State.Failed -> "Try again"
            else -> "Check"
        }
        button.visibility = if (s is State.Checking || s is State.Coming) INVISIBLE else VISIBLE
    }

    override fun applyTheme(theme: Theme) {
        version.style(theme, Globals.Type.ROW)
        status.style(theme, Globals.Type.ROW_SUMMARY, theme.muted)
        button.applyTheme(theme)
        (button.layoutParams as LayoutParams).marginStart = theme.dp(Globals.Space.CONTROL_GAP).toInt()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updates.addListener(onChange)
        refresh()
    }

    override fun onDetachedFromWindow() {
        updates.removeListener(onChange)
        super.onDetachedFromWindow()
    }
}
