package dev.bhavyam.min.ui.studio

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import dev.bhavyam.min.Globals
import dev.bhavyam.min.theme.Theme
import dev.bhavyam.min.ui.common.Themed
import dev.bhavyam.min.ui.common.style

/**
 * Typing in place (a clock text piece, a group's name): a field laid over it, with the keyboard up. Every
 * keystroke goes to [onChange] (home updates live behind it); done, back or a touch elsewhere
 * hands the final text to [onClose].
 */
@SuppressLint("ViewConstructor")
class PieceTextEditor(
    context: Context,
    private val onChange: (String) -> Unit,
    private val onClose: (String) -> Unit,
) : EditText(context), Themed {

    private val fill = GradientDrawable()
    private var open = false

    init {
        visibility = GONE
        isSingleLine = true
        imeOptions = EditorInfo.IME_ACTION_DONE
        background = fill
        setOnEditorActionListener { _, _, _ -> finish(); true }
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (open) onChange(s?.toString().orEmpty())
            }
        })
    }

    /** Over [at] (in the parent's coordinates), starting from [text]; [ask] says what to type while it is empty. */
    fun open(text: String, at: RectF, ask: String = "") {
        hint = ask
        setText(text)
        setSelection(length())
        translationX = at.left
        translationY = at.bottom + PAD * resources.displayMetrics.density
        visibility = VISIBLE
        open = true
        requestFocus()
        post { context.getSystemService(InputMethodManager::class.java).showSoftInput(this, 0) }
    }

    fun finish() {
        if (!open) return
        open = false
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
        clearFocus()
        visibility = GONE
        onClose(text.toString())
    }

    override fun applyTheme(theme: Theme) {
        style(theme, Globals.Type.EDITOR)
        setHintTextColor(theme.muted)
        fill.setColor(theme.surface)
        fill.cornerRadius = theme.radiusSurface
        val pad = (PAD * resources.displayMetrics.density).toInt()
        setPadding(pad * 2, pad, pad * 2, pad)
    }

    private companion object {
        const val PAD = 8f
    }
}
