package dev.bhavyam.min.ui.common

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import dev.bhavyam.min.Globals
import dev.bhavyam.min.icons.Icons
import dev.bhavyam.min.search.FuzzyMatcher
import dev.bhavyam.min.theme.Theme

/** The bar that narrows a list as you type in it (settings, widgets). [onChange] gets what was typed, ready for the [FuzzyMatcher]. */
@SuppressLint("ViewConstructor")
class FilterField(context: Context, hint: String, private val onChange: (String) -> Unit) : LinearLayout(context), Themed {

    private val icon = IconView(context, Icons.search, Globals.Space.ICON_BUTTON, muted = true)
    private val input = EditText(context).apply {
        this.hint = hint
        background = null
        setPadding(0, 0, 0, 0) // what is left of the platform's own box would push the words up
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable) = onChange(query)
        })
    }
    private val shape = GradientDrawable()

    val query: String get() = FuzzyMatcher.normalize(input.text)

    init {
        gravity = Gravity.CENTER_VERTICAL
        background = shape
        addView(icon)
        addView(input, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
    }

    fun set(text: String) {
        if (input.text.toString() != text) input.setText(text)
    }

    /** Lets go of the keyboard. */
    fun leave() {
        input.windowInsetsController?.hide(WindowInsets.Type.ime())
        input.clearFocus()
    }

    override fun applyTheme(theme: Theme) {
        icon.applyTheme(theme)
        input.style(theme, Globals.Type.ROW)
        input.setHintTextColor(theme.muted)
        shape.setColor(theme.glassBar)
        shape.cornerRadius = theme.radiusSurface
    }
}
