package com.example.gridime

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Test builds only: a pretend chat, to try holding Enter. Nothing leaves this page. The first box offers Send to keyboards,
 * as some chat apps do (Enter is a new line there); the second doesn't. Sending empties the box and restarts the keyboard on it,
 * the way chat apps do, while the button may still be down.
 */
class ChatHereActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.decorView.setBackgroundColor(Design.SURFACE_RAISED)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val m = (Design.SPACE_L * resources.displayMetrics.density).toInt()
        var count = 0
        val sent = TextView(this).apply { textSize = Design.TYPE_CAPTION; setTextColor(Design.TEXT_SECONDARY); text = "Nothing sent yet"; maxLines = 3 }
        fun box(words: String, offers: Boolean) = EditText(this).apply {
            hint = words; textSize = Design.TYPE_ROW; maxLines = 3; gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            if (offers) imeOptions = EditorInfo.IME_ACTION_SEND          // Android adds "Enter is a new line" to a box with several lines itself
            setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_SEND) return@setOnEditorActionListener false
                count++; sent.text = "Sent $count: ${text.toString().replace("\n", " ⏎ ")}"; setText("")
                getSystemService(InputMethodManager::class.java).restartInput(this)
                true
            }
        }
        val offers = box("This chat offers Send", true)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Design.SURFACE_RAISED); fitsSystemWindows = true
            setPadding(m, m / 2, m, 0)
            addView(sent); addView(offers); addView(box("This chat doesn't", false))
        })
        offers.requestFocus()
    }
}
