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
    /** True when the player moved the job off its own button (the mark shows). One that only stepped aside for two sticks has no mark. */
    val moved: Boolean = button != job,
    /** False when [button] isn't on this controller: the row says so, and a button can be given to it all the same. */
    private val there: Boolean = true,
    private val onPress: (ButtonMapRow) -> Unit
) : SettingRow(context, ButtonRemap.rowTitle(job), null) {

    /** The button it's on now, as a hint badge: the device picture lights it while this row has the focus. */
    val buttons: String = if (there) ButtonRemap.badge(button) else ""
    override var onPicture: (() -> OnPicture)? = { if (there) OnPicture.hint(buttons) else OnPicture.nothing("no button here does it") }

    init { if (line == null) minimumHeight = px(48f) else setLine(line); showButton() }

    /** Under the name: a few words, or a combination with its buttons. */
    fun setLine(text: String) { if (line != null) setSubtitle(text) }

    private fun showButton() {
        val badge = BadgeLineView(context, HintText.parse(if (there) buttons else "No button"), buttonStyle,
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
 * What two sticks borrows (1.4, U26): the two buttons that type, or the D-pad's arrows for the text cursor. The badge shows them,
 * the picture lights them, and [says] is what stands under it. A goes to where the pair is chosen ([go]); null: a quiet row.
 */
class BorrowedRow(context: Context, title: String, note: String?, val buttons: String, val says: List<String>, private val go: (() -> Unit)?) :
    SettingRow(context, title, note) {
    override var onPicture: (() -> OnPicture)? = { OnPicture.hint(buttons) }
    init {
        if (note == null) minimumHeight = px(48f)
        if (go == null) quietTitle()
        val badge = BadgeLineView(context, HintText.parse(buttons), buttonStyle, Design.TYPE_CAPTION, SettingsStyle.textSecondary, badgeScale = Design.BADGE_ROW)
        setControl(if (go == null) badge else LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; addView(badge)
            addView(ChevronView(context), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = (Design.SPACE_S * resources.displayMetrics.density).toInt() })
        })
    }
    override val interactive get() = go != null
    override fun activate() { val g = go ?: return; sounds?.confirm(); g() }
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
