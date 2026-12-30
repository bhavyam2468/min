package dev.bhavyam.min.ui.chat

import android.content.Context
import android.text.TextUtils
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.MinApp
import dev.bhavyam.min.settings.SettingControl
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.PressDrawable
import dev.bhavyam.min.ui.common.style

/** The conversations with the AI, latest first, in settings: touch one to go on with it, hold it to delete it. */
class ChatList(context: Context, private val settings: SettingsStore) : LinearLayout(context), SettingControl {

    private val app = MinApp.of(context)
    private var theme: Theme? = null
    private val changed: () -> Unit = { refresh() }
    override val view: View get() = this

    init {
        orientation = VERTICAL
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        app.chats.addListener(changed)
        refresh()
    }

    override fun onDetachedFromWindow() {
        app.chats.removeListener(changed)
        super.onDetachedFromWindow()
    }

    override fun refresh() {
        val all = app.chats.all
        if (all.size == childCount && all.indices.all { (getChildAt(it) as TextView).text.toString() == all[it].title }) return
        removeAllViews()
        for (chat in all) addView(TextView(context).apply {
            text = chat.title
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            background = PressDrawable(settings)
            setOnClickListener { app.ui?.openChat(chat, this) }
            setOnLongClickListener { app.ui?.heldChat(chat, this); true }
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        theme?.let(::applyTheme)
    }

    override fun applyTheme(theme: Theme) {
        this.theme = theme
        val pad = theme.dp(Globals.Space.SWATCH_GAP).toInt()
        for (i in 0 until childCount) (getChildAt(i) as TextView).apply {
            style(theme, Globals.Type.ROW)
            setPadding(0, pad, 0, pad)
            (background as PressDrawable).let {
                it.color = theme.pressed
                it.radius = theme.radiusInner
            }
        }
    }
}
