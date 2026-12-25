package com.example.gridime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * One job on the Buttons tab: its name, what it does, and the button it's on now as a badge at the end. A small
 * loop mark before the badge says the job was moved off its own button. A starts listening ([listen]): the next
 * button pressed gets the job (SettingsActivity does the rest).
 */
class ButtonMapRow(
    context: Context,
    /** The job, as the code of the button that has it out of the box. */
    val job: Int,
    /** The button that does it now. */
    private val button: Int,
    /** The row's second line, on screens with no picture beside the list to say it (null: one line, its name and its button). */
    private val line: String?,
    private val onPress: (ButtonMapRow) -> Unit
) : SettingRow(context, ButtonRemap.rowTitle(job), null) {

    /** The button it's on now, as a hint badge: the device picture lights it while this row has the focus. */
    val buttons: String = ButtonRemap.badge(button)

    /** True when the job isn't on its own button (the mark shows). */
    val moved: Boolean = button != job

    init { if (line == null) minimumHeight = px(48f) else setLine(line); showButton() }

    /** Under the name: a few words, or a combination with its buttons. */
    fun setLine(text: String) { if (line != null) setSubtitle(text) }

    private fun showButton() {
        val badge = BadgeLineView(context, HintText.parse(buttons), buttonStyle,
            Design.TYPE_CAPTION, SettingsStyle.textSecondary, badgeScale = Design.BADGE_ROW)
        setControl(if (!moved) badge else LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(MovedMark(context), LinearLayout.LayoutParams(MovedMark.sizePx(context), MovedMark.sizePx(context)).apply {
                marginEnd = (Design.SPACE_S * resources.displayMetrics.density).toInt() })
            addView(badge)
        })
    }

    /** Waiting for a button (true), or back to showing the one it's on (false). */
    fun listen(on: Boolean) {
        if (on) {
            setLine("Press the new button · D-pad cancels")
            setControl(TextView(context).apply {
                text = "Waiting"; textSize = Design.TYPE_ROW; typeface = SettingsStyle.medium
                setTextColor(SettingsStyle.accent)
            })
        } else {
            line?.let { setLine(it) }
            showButton()
        }
    }

    override fun activate() {
        sounds?.confirm()
        onPress(this)
    }
}

/**
 * "This job was moved": the loop icon (Icons.loop, the family's own) in your colour. It follows colour changes live,
 * because it reads the accent every time it draws.
 */
class MovedMark(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    init { contentDescription = "Moved from its own button"; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(sizePx(context), sizePx(context))

    override fun onDraw(canvas: Canvas) {
        Icons.line(line, dp, SettingsStyle.accent)
        Icons.loop(canvas, width / 2f, height / 2f, Design.ICON_CHEVRON * dp, line, fill)
    }

    companion object {
        fun sizePx(context: Context) = (2 * (Design.ICON_CHEVRON + 2f) * context.resources.displayMetrics.density).toInt()
    }
}
