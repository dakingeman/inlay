package com.example.gridime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** The top of "Inlay for Windows": a PC wearing your look, and the code that takes it there. Read, never picked; it stands still. */
class WindowsHeader(context: Context, settings: KeyboardSettings) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    val code = LookCode.of(settings).toString()
    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        fun px(v: Float) = (v * dp).roundToInt()
        val short = resources.configuration.screenHeightDp < 400; val narrow = resources.configuration.screenWidthDp < 420
        val edge = px(if (short) Design.SPACE_XS else Design.SPACE_L)
        setPadding(px(Design.SPACE_L), edge, px(Design.SPACE_L), edge)
        contentDescription = "Your look code: ${code.toList().joinToString(" ")}"
        val w = if (short) 92f else if (narrow) 104f else 148f
        addView(Pc(context, settings), LayoutParams(px(w), px(w * 0.74f)))
        addView(LinearLayout(context).apply { orientation = VERTICAL
            addView(TextView(context).apply { text = "Your look code"; textSize = Design.TYPE_ROW; typeface = SettingsStyle.medium; setTextColor(SettingsStyle.textPrimary) })
            addView(Code(context, code, settings), LayoutParams(LayoutParams.MATCH_PARENT, px(if (short) 30f else if (narrow) 34f else 44f)).apply { topMargin = px(if (short) Design.SPACE_XS else Design.SPACE_S) })
            addView(TextView(context).apply { text = when { settings.retroTheme -> "Type it on your PC. The theme is a secret: find it there too"
                settings.toneIndex == Palette.WALLPAPER -> "Type it on your PC. Wallpaper colours stay here"
                short -> "Type it once in Inlay on your PC"; else -> "Type it once in Inlay on your PC, and it looks and sounds like this one" }; textSize = Design.TYPE_CAPTION; setTextColor(SettingsStyle.textSecondary) },
                LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = px(if (short) Design.SPACE_XS else Design.SPACE_S) })
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(if (narrow) Design.SPACE_M else Design.SPACE_XL) })
    }

    /** The code on six keys of your own keyboard, three and three: easy to read across a room and to say out loud. */
    private class Code(context: Context, private val code: String, s: KeyboardSettings) : View(context) {
        private val dp = resources.displayMetrics.density; private val tone = s.tone
        private val round = (tone.look?.shape ?: s.keyShape).radiusDp * dp
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF()
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = SettingsStyle.medium }
        override fun onDraw(c: Canvas) {
            val gap = Design.SPACE_XS * dp; val split = Design.SPACE_M * dp
            val w = minOf(height * 0.86f, (width - 4 * gap - split) / 6f); var x = 0f
            ink.textSize = minOf(height * 0.52f, w * 0.66f); val base = height / 2f - (ink.ascent() + ink.descent()) / 2
            val key = if (Color.alpha(tone.key) < 255 || tone.key == Color.BLACK) Design.SURFACE_RAISED else tone.key
            for ((i, ch) in code.withIndex()) {
                r.set(x, 0f, x + w, height.toFloat()); fill.style = Paint.Style.FILL; fill.color = key; c.drawRoundRect(r, round, round, fill)
                r.inset(dp / 2, dp / 2); fill.style = Paint.Style.STROKE; fill.strokeWidth = Design.STROKE_HAIRLINE * dp; fill.color = Design.EDGE_CARD; c.drawRoundRect(r, round, round, fill)
                ink.color = Contrast.inkFor(key); c.drawText(ch.toString(), r.centerX(), base, ink)
                x += w + if (i == 2) split else gap
            }
        }
    }

    /** A flat PC screen with a small keyboard at its bottom, in the theme and highlight colour in use. */
    private class Pc(context: Context, s: KeyboardSettings) : View(context) {
        private val dp = resources.displayMetrics.density; private val tone = s.tone; private val accent = SettingsStyle.accent
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF()
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val screen = height * 0.84f; val line = Design.STROKE_ICON * dp; val round = 7 * dp
            p.style = Paint.Style.FILL; p.color = Design.SURFACE_BG; r.set(line / 2, line / 2, w - line / 2, screen); c.drawRoundRect(r, round, round, p)
            // the keyboard: four rows of keys, one of them lit
            val inset = 5 * dp; val kb = RectF(inset, screen * 0.42f, w - inset, screen - inset + line / 2)
            p.color = if (tone.clear) Design.SURFACE_CARD else tone.background; c.drawRoundRect(kb, 4 * dp, 4 * dp, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = dp; p.color = Design.EDGE_CARD; c.drawRoundRect(kb, 4 * dp, 4 * dp, p); p.style = Paint.Style.FILL
            val pad = 4 * dp; val g = 1.6f * dp; val kw = (kb.width() - 2 * pad - 9 * g) / 10; val kh = (kb.height() - 2 * pad - 3 * g) / 4
            for (row in 0..3) for (i in 0..9) {
                if (row == 3 && i in 3..6) continue
                val x = kb.left + pad + i * (kw + g); val y = kb.top + pad + row * (kh + g)
                p.color = if (row == 1 && i == 5) accent else if (tone.key == Color.BLACK || Color.alpha(tone.key) < 255) Design.SURFACE_RAISED else tone.key
                c.drawRoundRect(x, y, x + kw, y + kh, 1.6f * dp, 1.6f * dp, p)
            }
            p.color = if (tone.key == Color.BLACK || Color.alpha(tone.key) < 255) Design.SURFACE_RAISED else tone.key
            val y = kb.top + pad + 3 * (kh + g); c.drawRoundRect(kb.left + pad + 3 * (kw + g), y, kb.left + pad + 6 * (kw + g) + kw, y + kh, 1.6f * dp, 1.6f * dp, p)
            // the frame and the foot
            p.style = Paint.Style.STROKE; p.strokeWidth = line; p.strokeCap = Paint.Cap.ROUND; p.color = SettingsStyle.textSecondary
            c.drawRoundRect(r, round, round, p); c.drawLine(w / 2, screen, w / 2, height - line, p); c.drawLine(w * 0.34f, height - line, w * 0.66f, height - line, p)
        }
    }
}
