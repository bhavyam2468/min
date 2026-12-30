package dev.bhavyam.min.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import dev.bhavyam.min.Globals
import dev.bhavyam.min.settings.SettingsStore
import dev.bhavyam.min.settings.Text
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.common.style

/** Where a [Text] setting is typed: the bare words, no box, kept as they are typed. */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class TextEntry(context: Context, private val entry: Text, private val settings: SettingsStore) : EditText(context), Themed {

    init {
        hint = entry.hint
        contentDescription = entry.title
        isSingleLine = true
        background = null
        setPadding(0, 0, 0, 0) // what is left of the platform's own box would push the words up
        inputType = InputType.TYPE_CLASS_TEXT or
            if (entry.secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        refresh()
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable) {
                if (s.toString().trim() != settings[entry]) settings[entry] = s.toString()
            }
        })
    }

    /** Re-read the setting (it may have changed over adb). */
    fun refresh() {
        val value = settings[entry]
        if (text.toString().trim() != value) setText(value)
    }

    override fun applyTheme(theme: Theme) {
        style(theme, Globals.Type.FIELD)
        setHintTextColor(theme.muted)
    }
}
