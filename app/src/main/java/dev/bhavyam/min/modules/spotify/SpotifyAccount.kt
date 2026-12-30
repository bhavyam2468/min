package dev.bhavyam.min.modules.spotify

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.settings.SettingControl
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.settings.Text
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.TokenButton
import dev.bhavyam.min.ui.common.style
import dev.bhavyam.min.ui.settings.TextEntry

/**
 * The Spotify account on its settings page. Not connected, it is the three steps Spotify asks for,
 * each with the one thing it needs beside it (its site, the address to copy, where the ID goes),
 * then the button that connects; connected, only a line saying so and the way out.
 */
@SuppressLint("ViewConstructor")
internal class SpotifyAccount(
    context: Context,
    private val auth: SpotifyAuth,
    private val player: WarmPlayer,
    clientId: Text,
    settings: SettingsStore,
) : LinearLayout(context), SettingControl {

    override val view get() = this

    /** A numbered step: what to do, and under or beside it what it takes. */
    private class Step(val number: TextView, val words: TextView, val row: LinearLayout)

    private val dashboard = TokenButton(context, settings).apply {
        text = "Open"
        setOnClickListener { Launch.start(context, this, Intent(Intent.ACTION_VIEW, Uri.parse(DASHBOARD)), TAG) }
    }
    private val copy = TokenButton(context, settings).apply {
        text = COPY
        setOnClickListener { copyAddress() }
    }
    private val id = TextEntry(context, clientId, settings)
    private val steps = listOf(
        step(1, "Make an app on Spotify's site", dashboard),
        step(2, "Give it this redirect address\n${auth.redirectUri}", copy),
        step(3, "Copy its Client ID here", null).also { (it.words.parent as LinearLayout).addView(id, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) },
    )
    private val status = TextView(context)
    private val action = TokenButton(context, settings).apply {
        setOnClickListener { if (auth.isConnected) player.disconnect() else auth.startLogin(context) }
    }
    private val resetCopy = Runnable { copy.text = COPY }
    private val onChange = { refresh() }

    init {
        orientation = VERTICAL
        for (s in steps) addView(s.row)
        addView(
            LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(status, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                addView(action)
            },
        )
        refresh()
    }

    private fun step(n: Int, words: String, control: View?): Step {
        val number = TextView(context).apply { text = n.toString() }
        val label = TextView(context).apply { text = words }
        // The number and the words' first line stand level with the button's label, however many lines the words take.
        val row = LinearLayout(context).apply {
            gravity = Gravity.TOP
            isBaselineAligned = false
            addView(number)
            addView(
                LinearLayout(context).apply {
                    orientation = VERTICAL
                    addView(label)
                },
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f),
            )
            control?.let(::addView)
        }
        return Step(number, label, row)
    }

    private fun copyAddress() {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText(auth.redirectUri, auth.redirectUri))
        copy.text = "Copied"
        removeCallbacks(resetCopy)
        postDelayed(resetCopy, COPIED_MS)
    }

    override fun refresh() {
        val connected = auth.isConnected
        id.refresh()
        for (s in steps) s.row.visibility = if (connected) GONE else VISIBLE
        status.text = auth.statusNote.ifEmpty { if (!connected) "" else if (player.isAppRemoteConnected) "Connected, ready to play" else "Connected" }
        action.text = if (connected) "Disconnect" else "Connect"
    }

    override fun applyTheme(theme: Theme) {
        val gap = theme.dp(Globals.Space.CONTROL_GAP).toInt()
        setPadding(0, gap, 0, 0)
        for (button in listOf(dashboard, copy, action)) button.applyTheme(theme)
        val level = copy.paddingTop
        for (s in steps) {
            s.number.setPadding(0, level, 0, 0)
            s.words.setPadding(0, level, 0, 0)
            s.number.style(theme, Globals.Type.FIELD, theme.muted)
            s.number.minWidth = gap + gap / 2
            s.words.style(theme, Globals.Type.FIELD)
            s.row.setPadding(0, 0, 0, gap)
        }
        id.applyTheme(theme)
        id.setPadding(0, gap / 2, 0, 0)
        status.style(theme, Globals.Type.ROW_SUMMARY, theme.muted)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        auth.addListener(onChange)
        player.addListener(onChange)
        refresh()
    }

    override fun onDetachedFromWindow() {
        auth.removeListener(onChange)
        player.removeListener(onChange)
        removeCallbacks(resetCopy)
        super.onDetachedFromWindow()
    }

    private companion object {
        const val DASHBOARD = "https://developer.spotify.com/dashboard"
        const val TAG = "min/spotify"
        const val COPY = "Copy"
        const val COPIED_MS = 1_500L
    }
}
