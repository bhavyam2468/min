package dev.bhavyam.min.about

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Outline
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.bhavyam.min.Globals
import dev.bhavyam.min.core.Launch
import dev.bhavyam.min.settings.SettingControl
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.style

/** Who makes min: their picture, name and words, as on GitHub. A tap opens the profile. */
@SuppressLint("ViewConstructor")
internal class AuthorCard(context: Context, private val author: Author) : LinearLayout(context), SettingControl {

    override val view get() = this

    private var corner = 0f
    private val picture = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, corner)
        }
    }
    private val name = TextView(context)
    private val words = TextView(context)

    init {
        gravity = Gravity.CENTER_VERTICAL
        val side = (Globals.Space.EMBLEM_TOP * resources.displayMetrics.density).toInt()
        addView(picture, LayoutParams(side, side))
        addView(
            LinearLayout(context).apply {
                orientation = VERTICAL
                addView(name)
                addView(words)
            },
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = (Globals.Space.EMBLEM_GAP * resources.displayMetrics.density).toInt() },
        )
        setOnClickListener { Launch.start(context, this, Intent(Intent.ACTION_VIEW, Uri.parse(Author.PROFILE)), "min/author") }
        refresh()
    }

    override fun refresh() {
        name.text = author.name
        words.text = author.words.ifEmpty { "Makes min" }
        picture.setImageBitmap(author.picture)
    }

    override fun applyTheme(theme: Theme) {
        name.style(theme, Globals.Type.RESULT, strong = true)
        words.style(theme, Globals.Type.ROW_SUMMARY, theme.muted)
        corner = theme.radiusOf(theme.dp(Globals.Space.EMBLEM_TOP))
        picture.setBackgroundColor(Theme.withAlpha(theme.text, Globals.Alpha.TILE))
        picture.invalidateOutline()
    }

    /** The profile is only asked for once this page is really looked at. */
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) author.refresh(::refresh)
    }
}
