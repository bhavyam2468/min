package dev.bhavyam.min.modules.answers

import android.annotation.SuppressLint
import android.content.Context
import android.text.format.Formatter
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.settings.SettingControl
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.TokenButton
import dev.bhavyam.min.ui.common.style

/**
 * The offline dictionary's one control, under its settings row: a button that reads what it will do
 * ("Download · 16 MB", "Downloading · 43%" to cancel, "Remove" beside how much space it takes), kept
 * current while the settings screen is open.
 */
@SuppressLint("ViewConstructor")
internal class DictionaryRow(
    context: Context,
    private val store: DictionaryStore,
    settings: SettingsStore,
) : LinearLayout(context), SettingControl {

    override val view get() = this

    private val status = TextView(context)
    private val action = TokenButton(context, settings)
    private val onChange = { refresh() }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, (Globals.Space.CONTROL_GAP * resources.displayMetrics.density).toInt(), 0, 0)
        addView(status, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(action, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        action.setOnClickListener {
            when (store.state) {
                is DictionaryStore.State.Downloading -> store.cancel()
                is DictionaryStore.State.Installed -> store.remove()
                else -> store.download()
            }
        }
        refresh()
    }

    override fun refresh() {
        val state = store.state
        status.text = when (state) {
            is DictionaryStore.State.Installed -> "Installed · ${size(state.bytes)}"
            DictionaryStore.State.Failed -> "Download failed"
            else -> ""
        }
        status.visibility = if (status.text.isEmpty()) GONE else VISIBLE
        action.text = when (state) {
            DictionaryStore.State.Missing -> "Download · ${size(DictionaryStore.DOWNLOAD_BYTES)}"
            is DictionaryStore.State.Downloading -> "Downloading · ${state.percent}%"
            is DictionaryStore.State.Installed -> "Remove"
            DictionaryStore.State.Failed -> "Try again"
        }
    }

    override fun applyTheme(theme: Theme) {
        status.style(theme, Globals.Type.ROW_SUMMARY, theme.muted)
        action.applyTheme(theme)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        store.addListener(onChange)
        refresh()
    }

    override fun onDetachedFromWindow() {
        store.removeListener(onChange)
        super.onDetachedFromWindow()
    }

    private fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
}
