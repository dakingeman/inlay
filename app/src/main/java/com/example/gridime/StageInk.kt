package com.example.gridime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * How the stage draws its small things, so they are equally sharp on every screen: lines are a whole number of pixels
 * wide, edges sit on whole pixels, colours are solid (never see-through over something else), and a sign's line grows
 * with the sign, so a small one and a large one look like one family.
 */
object StageInk {
    /** [v] dp as a line: a whole number of pixels, at least one. */
    fun line(dp: Float, v: Float) = max(1f, (v * dp).roundToInt().toFloat())
    /** The line of a sign that reaches [s] pixels to each side. */
    fun signLine(s: Float) = max(1f, (s * Design.STAGE_SIGN_LINE).roundToInt().toFloat())
    fun snap(q: RectF) = q.apply { set(left.roundToInt().toFloat(), top.roundToInt().toFloat(), right.roundToInt().toFloat(), bottom.roundToInt().toFloat()) }

    /** A card: its edge and its ground as two solid shapes, corners parallel. */
    fun card(c: Canvas, p: Paint, q: RectF, round: Float, ground: Int, edge: Int, wide: Float) { val r = snap(RectF(q)); p.shader = null; p.style = Paint.Style.FILL
        p.color = edge; c.drawRoundRect(r, round, round, p); r.inset(wide, wide); val k = max(0f, round - wide); p.color = ground; c.drawRoundRect(r, k, k, p) }

    /** Centred so that its line falls on whole pixels: an even line on the grid, an odd one between. */
    fun sign(c: Canvas, x: Float, y: Float, s: Float, colour: Int, p: Paint, draw: (Canvas, Float, Float, Float, Paint) -> Unit) { val w = signLine(s); val half = if (w.toInt() % 2 == 1) .5f else 0f
        Icons.line(p, 1f, colour); p.strokeWidth = w; draw(c, floor(x) + half, floor(y) + half, s.roundToInt().toFloat(), p) }

    /** A sign on its own small tile: every row of a list has the same one. [side]: the tile's side. */
    fun tile(c: Canvas, x: Float, y: Float, side: Float, dp: Float, colour: Int, p: Paint, draw: (Canvas, Float, Float, Float, Paint) -> Unit) { val k = side.roundToInt() / 2 * 2f; val l = (x - k / 2).roundToInt().toFloat(); val t = (y - k / 2).roundToInt().toFloat()
        card(c, p, RectF(l, t, l + k, t + k), k * .28f, Design.STAGE_TILE_ON, Design.STAGE_TILE_EDGE, line(dp, Design.STROKE_HAIRLINE)); sign(c, l + k / 2, t + k / 2, k * .25f, colour, p, draw) }
}

/** The signs for the small news, drawn like the ones in Settings ([Sign]): each shows the thing itself. */
enum class NewsSign(private val shape: SignPen.() -> Unit) {
    ROW({ box(-1.0, -.8, 1.0, .8, .28); line(-1.0, -.2, 1.0, -.2); line(-.34, -.8, -.34, -.2); line(.34, -.8, .34, -.2) }),
    LOCK({ box(-.74, -.12, .74, .92, .26); line(-.42, -.12, -.42, -.46); arc(0.0, -.46, .42, 180.0, 180.0); line(.42, -.46, .42, -.12); dot(0.0, .4, .14) }),
    SOUND({ speaker() }),
    TIME({ ring(0.0, 0.0, .93); line(0.0, -.5, 0.0, 0.0, .36, .22) }),
    SPACE({ line(-.95, -.28, -.95, .34, .95, .34, .95, -.28) }),
    PHONE({ box(-.6, -1.0, .6, 1.0, .28); line(-.2, -.42, .2, -.42); line(-.2, -.02, .2, -.02) }),
    PAD({ pad() }),
    HOME({ box(-1.0, -.74, 1.0, .74, .3); line(-.36, .34, .36, .34) });

    fun draw(c: Canvas, cx: Float, cy: Float, s: Float, line: Paint) = SignPen(c, cx, cy, s, line).run { shape(); done() }
}
