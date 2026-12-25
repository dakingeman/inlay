package com.example.gridime

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout

/** Test builds only: one text box and nothing else, to try the real keyboard in. */
class TypeHereActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.decorView.setBackgroundColor(Design.SURFACE_RAISED)      // what shows between the halves is this page
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val dp = resources.displayMetrics.density
        val box = EditText(this).apply {
            hint = "Type here"; textSize = Design.TYPE_HEADER; gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Design.SURFACE_RAISED); fitsSystemWindows = true
            val m = (Design.SPACE_XL * dp).toInt(); setPadding(m, m, m, m)
            addView(box, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        })
        box.requestFocus()
    }
}
