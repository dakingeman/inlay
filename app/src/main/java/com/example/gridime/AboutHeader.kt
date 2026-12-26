package com.example.gridime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** The top of About: Inlay's own icon, the version (the first thing a report asks for), and what Inlay promises. Read, never picked. */
class AboutHeader(context: Context, version: String) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        fun px(v: Float) = (v * dp).roundToInt()
        // A short screen (small 4:3): small enough that the page still starts at its top with the first row lit
        val short = resources.configuration.screenHeightDp < 400
        setPadding(px(Design.SPACE_L), px(if (short) Design.SPACE_S else Design.SPACE_XL), px(Design.SPACE_L), px(if (short) Design.SPACE_S else Design.SPACE_L))
        addView(Mark(context), LayoutParams(px(if (short) 40f else 56f), px(if (short) 40f else 56f)))
        addView(LinearLayout(context).apply { orientation = VERTICAL
            addView(TextView(context).apply { text = "Inlay $version"; textSize = Design.TYPE_TITLE; typeface = SettingsStyle.medium; setTextColor(SettingsStyle.textPrimary) })
            addView(TextView(context).apply { text = if (short) "Free. No internet, no account, no tracking" else "Free and open source. No internet, no account, no tracking"; textSize = Design.TYPE_CAPTION; setTextColor(SettingsStyle.textSecondary) },
                LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = px(Design.SPACE_XS) })
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(Design.SPACE_L) })
    }
    /** The app's own icon file, cut to its keys on a rounded tile (a launcher would cut it to its own shape). A vector, so it stays sharp. */
    private class Mark(context: Context) : View(context) {
        private val back = context.getDrawable(R.drawable.ic_launcher_background)!!
        private val keys = context.getDrawable(R.drawable.ic_launcher_foreground)!!
        private val tile = Path()
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Design.EDGE_CARD; strokeWidth = 2 * Design.STROKE_HAIRLINE * resources.displayMetrics.density }
        override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
            val u = w / 72f          // the icon is 108 units, its keys sit in the middle 72 (half a unit high)
            for (d in listOf(back, keys)) d.setBounds((-18 * u).roundToInt(), (-17.5f * u).roundToInt(), (90 * u).roundToInt(), (90.5f * u).roundToInt())
            tile.rewind(); tile.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 17 * u, 17 * u, Path.Direction.CW)
        }
        override fun onDraw(c: Canvas) {
            c.save(); c.clipPath(tile); back.draw(c); keys.draw(c); c.drawPath(tile, edge); c.restore()
        }
    }
}
