package com.example.gridime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Every line icon Inlay draws, in one place: change one here and it changes on the keyboard, in Settings
 * and in the tour together. All of them share one line ([Design.STROKE_ICON], round ends and corners),
 * so they always look like one family. [IconSheetTest] draws every one at every size it's used and checks
 * its lines stay inside its box.
 *
 * Each takes its centre and its size `s` (half its width, in pixels); the caller picks the colour.
 */
object Icons {
    // One line for the whole icon: the quiet icons are see-through, and two lines crossing came out brighter where they met
    private val whole = Path()
    private inline fun one(canvas: Canvas, paint: Paint, make: Path.() -> Unit) { whole.rewind(); whole.make(); canvas.drawPath(whole, paint) }
    private fun Path.line(x0: Float, y0: Float, x1: Float, y1: Float) { moveTo(x0, y0); lineTo(x1, y1) }

    /** Sets [paint] up as an icon line, [unit] pixels per dp (the keyboard passes its own scale). */
    fun line(paint: Paint, unit: Float, colour: Int): Paint = paint.apply {
        style = Paint.Style.STROKE
        strokeWidth = Design.STROKE_ICON * unit
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = colour
    }

    /** Shift: an outline arrow (off), filled (once), filled with a bar under it (caps lock). */
    fun shift(canvas: Canvas, cx: Float, cy: Float, s: Float, state: ShiftState, paint: Paint) {
        paint.style = if (state == ShiftState.OFF) Paint.Style.STROKE else Paint.Style.FILL_AND_STROKE
        val top = if (state == ShiftState.LOCK) cy - s * 1.25f else cy - s
        canvas.drawPath(Path().apply {
            moveTo(cx, top)
            lineTo(cx + s, top + s)
            lineTo(cx + s * 0.4f, top + s)
            lineTo(cx + s * 0.4f, top + s * 1.9f)
            lineTo(cx - s * 0.4f, top + s * 1.9f)
            lineTo(cx - s * 0.4f, top + s)
            lineTo(cx - s, top + s)
            close()
        }, paint)
        if (state == ShiftState.LOCK) {
            paint.style = Paint.Style.FILL
            canvas.drawRoundRect(cx - s * 0.6f, top + s * 2.2f, cx + s * 0.6f, top + s * 2.5f, s * 0.15f, s * 0.15f, paint)
        }
        paint.style = Paint.Style.STROKE
    }

    fun backspace(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        one(canvas, paint) {
            moveTo(cx - s * 1.2f, cy)
            lineTo(cx - s * 0.5f, cy - s * 0.8f)
            lineTo(cx + s * 1.2f, cy - s * 0.8f)
            lineTo(cx + s * 1.2f, cy + s * 0.8f)
            lineTo(cx - s * 0.5f, cy + s * 0.8f)
            close()
            line(cx, cy - s * 0.35f, cx + s * 0.7f, cy + s * 0.35f)
            line(cx + s * 0.7f, cy - s * 0.35f, cx, cy + s * 0.35f)
        }
    }

    /** Undo: a U-turn arrow pointing back, the shape every major app uses. */
    fun undo(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        val top = cy - s * 0.45f
        val bottom = cy + s * 0.85f
        canvas.drawPath(Path().apply {
            moveTo(cx - s * 1.05f, top)
            lineTo(cx + s * 0.3f, top)
            cubicTo(cx + s * 1.25f, top, cx + s * 1.25f, bottom, cx + s * 0.3f, bottom)
            lineTo(cx - s * 0.3f, bottom)
        }, paint)
        canvas.drawPath(Path().apply {
            moveTo(cx - s * 0.55f, top - s * 0.5f)
            lineTo(cx - s * 1.05f, top)
            lineTo(cx - s * 0.55f, top + s * 0.5f)
        }, paint)
    }

    /** Enter: what it does in this box. Search, Go, Send, Next field and Done, or the arrow for a new line. */
    fun enter(canvas: Canvas, cx: Float, cy: Float, s0: Float, paint: Paint, look: EnterLook) {
        val s = s0 * 1.08f
        when (look) {
            EnterLook.NEW_LINE -> newLine(canvas, cx, cy, s0, paint)
            EnterLook.SEARCH -> one(canvas, paint) {
                val r = s * 0.68f; val x = cx - s * 0.18f; val y = cy - s * 0.18f
                addCircle(x, y, r, Path.Direction.CW); line(x + r * 0.7071f, y + r * 0.7071f, cx + s * 0.92f, cy + s * 0.92f)
            }
            EnterLook.GO -> one(canvas, paint) {
                val x = cx - s * 0.08f          // the head is the heavy end: a touch left looks centred
                line(x - s * 0.98f, cy, x + s * 0.98f, cy)
                moveTo(x + s * 0.28f, cy - s * 0.7f); lineTo(x + s * 0.98f, cy); lineTo(x + s * 0.28f, cy + s * 0.7f)
            }
            EnterLook.SEND -> one(canvas, paint) {
                val k = s * 0.95f; val x = cx - s * 0.06f; val y = cy + s * 0.06f
                moveTo(x + k, y - k); lineTo(x + k * 0.3f, y + k); lineTo(x - k * 0.1f, y + k * 0.1f); lineTo(x - k, y - k * 0.3f); close()
                line(x + k, y - k, x - k * 0.1f, y + k * 0.1f)
            }
            EnterLook.NEXT -> one(canvas, paint) {
                val x = cx - s * 0.09f
                line(x - s, cy, x + s * 0.55f, cy)
                moveTo(x - s * 0.08f, cy - s * 0.64f); lineTo(x + s * 0.55f, cy); lineTo(x - s * 0.08f, cy + s * 0.64f)
                line(x + s, cy - s * 0.7f, x + s, cy + s * 0.7f)
            }
            EnterLook.DONE -> one(canvas, paint) { moveTo(cx - s * 0.9f, cy + s * 0.05f); lineTo(cx - s * 0.25f, cy + s * 0.7f); lineTo(cx + s * 0.95f, cy - s * 0.6f) }
        }
    }

    /** A lock: the copy waiting to be pasted is private. */
    fun lock(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) = one(canvas, paint) {
        addRoundRect(cx - s * 0.72f, cy - s * 0.12f, cx + s * 0.72f, cy + s * 0.95f, s * 0.26f, s * 0.26f, Path.Direction.CW)
        moveTo(cx - s * 0.44f, cy - s * 0.12f); lineTo(cx - s * 0.44f, cy - s * 0.5f)
        arcTo(cx - s * 0.44f, cy - s * 0.94f, cx + s * 0.44f, cy - s * 0.06f, 180f, 180f, false)
        lineTo(cx + s * 0.44f, cy - s * 0.12f)
    }

    private fun newLine(canvas: Canvas, cx: Float, cy0: Float, s: Float, paint: Paint) {
        // Lifted a tenth: the arrowhead's weight sits low, so drawn on the maths centre it looked low (IconSheetTest)
        val cy = cy0 - s * 0.1f
        canvas.drawPath(Path().apply {
            moveTo(cx + s, cy - s * 0.7f)
            lineTo(cx + s, cy + s * 0.3f)
            lineTo(cx - s, cy + s * 0.3f)
            moveTo(cx - s * 0.35f, cy - s * 0.35f)
            lineTo(cx - s, cy + s * 0.3f)
            lineTo(cx - s * 0.35f, cy + s * 0.95f)
        }, paint)
    }

    /** The clipboard's clock. */
    /** Voice typing: a microphone (a rounded capsule, its cradle and stand), in the clock's and gear's stroke. */
    fun mic(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        val w = s * 0.32f; val r = s * 0.76f; val mid = cy - s * 0.12f
        one(canvas, paint) {
            addRoundRect(cx - w, cy - s, cx + w, cy + s * 0.14f, w, w, Path.Direction.CW)
            // the cradle keeps clear of the capsule all the way round
            moveTo(cx + r, mid - s * 0.08f); lineTo(cx + r, mid)
            arcTo(cx - r, mid - r, cx + r, mid + r, 0f, 180f, false)
            lineTo(cx - r, mid - s * 0.08f)
            line(cx, mid + r, cx, cy + s)
        }
    }

    fun clock(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        one(canvas, paint) {
            addCircle(cx, cy, s, Path.Direction.CW)
            moveTo(cx, cy - s * 0.55f); lineTo(cx, cy); lineTo(cx + s * 0.42f, cy + s * 0.2f)
        }
    }

    /**
     * Settings: a cog with six square-cut teeth and a round hole, drawn as one outline, so it reads as a
     * gear at any size (lines for teeth looked like a sun when small; eight teeth crowded each other, 1.4).
     */
    fun gear(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        val outer = s * 1.04f; val root = s * 0.74f; val teeth = 6
        val tip = Math.toRadians(11.0); val base = Math.toRadians(17.5)
        val cog = whole.apply { rewind() }
        for (i in 0 until teeth) {
            val a = 2 * PI * i / teeth - PI / 2
            fun pt(r: Float, ang: Double) = (cx + r * cos(ang).toFloat()) to (cy + r * sin(ang).toFloat())
            val pts = listOf(pt(root, a - base), pt(outer, a - tip), pt(outer, a + tip), pt(root, a + base))
            pts.forEachIndexed { j, (x, y) -> if (i == 0 && j == 0) cog.moveTo(x, y) else cog.lineTo(x, y) }
            // the root between this tooth and the next follows the circle
            val next = 2 * PI * (i + 1) / teeth - PI / 2 - base
            val from = Math.toDegrees(a + base).toFloat(); val sweep = Math.toDegrees(next - (a + base)).toFloat()
            cog.arcTo(RectF(cx - root, cy - root, cx + root, cy + root), from, sweep)
        }
        cog.close()
        cog.addCircle(cx, cy, s * 0.29f, Path.Direction.CW)
        canvas.drawPath(cog, paint)
    }

    /**
     * A pin (a clip kept in the clipboard): a push pin seen from the side, head, body and needle, in the icons' own
     * line weight. [s] is its half height.
     */
    fun pin(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        val headW = s * 0.62f; val bodyW = s * 0.36f
        val headTop = cy - s; val headBottom = cy - s * 0.62f
        val bodyBottom = cy + s * 0.1f; val plate = cy + s * 0.1f
        canvas.drawRoundRect(cx - headW / 2f, headTop, cx + headW / 2f, headBottom, s * 0.08f, s * 0.08f, paint)
        canvas.drawPath(Path().apply {
            moveTo(cx - bodyW / 2f, headBottom); lineTo(cx - bodyW / 2f, bodyBottom - s * 0.12f)
            lineTo(cx - s * 0.62f, plate); lineTo(cx + s * 0.62f, plate)
            lineTo(cx + bodyW / 2f, bodyBottom - s * 0.12f); lineTo(cx + bodyW / 2f, headBottom)
        }, paint)
        canvas.drawLine(cx, plate, cx, cy + s, paint)
    }

    // ---- The top row's tools (1.3, optional): one family with the mic, clock and gear: the same line, round ends,
    // drawn in a box [s] each side of the centre, so they all look the same size

    /** Select: a stretch of text marked out, with the text cursor at its end (where the selection grows from). */
    fun select(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        val beam = cx + s * 0.62f
        // the marked words: a rounded band that stops short of the cursor
        val r = s * 0.2f; val serif = s * 0.24f
        one(canvas, paint) {
            addRoundRect(cx - s, cy - s * 0.46f, beam - s * 0.34f, cy + s * 0.46f, r, r, Path.Direction.CW)
            // the text cursor: a beam with short serifs top and bottom
            line(beam, cy - s, beam, cy + s)
            line(beam - serif, cy - s, beam + serif, cy - s)
            line(beam - serif, cy + s, beam + serif, cy + s)
        }
    }

    /** Cut: scissors, blades up. */
    fun cut(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        val ring = s * 0.32f; val ly = cy + s * 0.68f; val lx = cx - s * 0.5f; val rx = cx + s * 0.5f
        one(canvas, paint) {
            addCircle(lx, ly, ring, Path.Direction.CW); addCircle(rx, ly, ring, Path.Direction.CW)
            // each blade leaves its ring towards the middle and crosses the other above it
            line(lx + ring * 0.6f, ly - ring * 0.8f, cx + s * 0.55f, cy - s)
            line(rx - ring * 0.6f, ly - ring * 0.8f, cx - s * 0.55f, cy - s)
        }
    }

    /** Copy: two sheets, the copy in front; the one behind shows only where it isn't covered. */
    fun copy(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        val r = s * 0.22f; val x0 = cx - s * 0.92f; val x1 = cx + s * 0.34f; val y0 = cy - s; val y1 = cy + s * 0.36f
        one(canvas, paint) {
            addRoundRect(cx - s * 0.34f, cy - s * 0.36f, cx + s * 0.92f, cy + s, r, r, Path.Direction.CW)
            // the sheet behind: an open line round its three clear corners
            moveTo(x0 + r, y1); quadTo(x0, y1, x0, y1 - r)
            lineTo(x0, y0 + r); quadTo(x0, y0, x0 + r, y0)
            lineTo(x1 - r, y0); quadTo(x1, y0, x1, y0 + r)
        }
    }

    /** Paste: a clipboard, its clip at the top, a sheet's two lines on it. */
    fun paste(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        val r = s * 0.2f; val gap = paint.strokeWidth * 1.2f
        val board = RectF(cx - s * 0.78f, cy - s * 0.78f, cx + s * 0.78f, cy + s)
        val clip = RectF(cx - s * 0.36f, cy - s, cx + s * 0.36f, cy - s * 0.58f)
        canvas.save()
        canvas.clipOutRect(RectF(clip).apply { inset(-gap, -gap) })
        canvas.drawRoundRect(board, r, r, paint)
        canvas.restore()
        canvas.drawRoundRect(clip, r * 0.6f, r * 0.6f, paint)
        canvas.drawLine(cx - s * 0.4f, cy - s * 0.1f, cx + s * 0.4f, cy - s * 0.1f, paint)
        canvas.drawLine(cx - s * 0.4f, cy + s * 0.38f, cx + s * 0.18f, cy + s * 0.38f, paint)
    }

    /** A tick (finished set-up steps, the chosen colour swatch). [s] is the circle it sits in. */
    fun check(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        val g = s * 0.44f
        canvas.drawPath(Path().apply {
            moveTo(cx - g, cy)
            lineTo(cx - g * 0.25f, cy + g * 0.7f)
            lineTo(cx + g, cy - g * 0.6f)
        }, paint)
    }

    /** A chevron pointing right (rows that open something, the option pickers) or left. [s] is its half height. */
    fun chevron(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint, left: Boolean = false) {
        val d = if (left) -1f else 1f
        canvas.drawPath(Path().apply {
            moveTo(cx - d * s * 0.5f, cy - s)
            lineTo(cx + d * s * 0.5f, cy)
            lineTo(cx - d * s * 0.5f, cy + s)
        }, paint)
    }

    /** The loop sign beside the tour's loop bar: a circle with a gap and an arrowhead at its end. */
    fun loop(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint, fill: Paint) {
        val ring = Path()
        for (i in 0..LOOP_POINTS) {        // traced point by point, so every renderer draws it the same
            val t = Math.toRadians((LOOP_START + LOOP_SWEEP * i / LOOP_POINTS).toDouble())
            val px = cx + s * cos(t).toFloat(); val py = cy + s * sin(t).toFloat()
            if (i == 0) ring.moveTo(px, py) else ring.lineTo(px, py)
        }
        canvas.drawPath(ring, paint)
        val end = Math.toRadians((LOOP_START + LOOP_SWEEP).toDouble())
        val ex = cx + s * cos(end).toFloat(); val ey = cy + s * sin(end).toFloat()
        val tx = -sin(end).toFloat(); val ty = cos(end).toFloat()   // the way the arc runs at its end (clockwise)
        val a = s * 0.56f
        fill.color = paint.color
        fill.style = Paint.Style.FILL
        canvas.drawPath(Path().apply {
            moveTo(ex + tx * a, ey + ty * a)
            lineTo(ex - ty * a * 0.9f, ey + tx * a * 0.9f)
            lineTo(ex + ty * a * 0.9f, ey - tx * a * 0.9f)
            close()
        }, fill)
    }

    /** A magnifier: Find's search box, and the Find pill on small screens. [s] is its lens's radius. */
    fun magnifier(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint) {
        canvas.drawCircle(cx - 0.2f * s, cy - 0.2f * s, s, paint)
        canvas.drawLine(cx + 0.51f * s, cy + 0.51f * s, cx + 1.23f * s, cy + 1.23f * s, paint)
    }

    /** A small keyboard (the remote's "show the keyboard" key in Settings). [s] is half its width. */
    fun keyboard(canvas: Canvas, cx: Float, cy: Float, s: Float, paint: Paint, fill: Paint) {
        val kw = 2 * s; val kh = kw * 11f / 16f
        val k = RectF(cx - kw / 2, cy - kh / 2, cx + kw / 2, cy + kh / 2)
        canvas.drawRoundRect(k, kw * 0.156f, kw * 0.156f, paint)
        fill.color = paint.color
        fill.style = Paint.Style.FILL
        for (row in 0..1) for (col in 0..3) canvas.drawCircle(k.left + kw * (col + 1) / 5f, k.top + kh * (row + 1) / 3.6f, kw * 0.056f, fill)
        canvas.drawLine(k.left + kw * 0.3f, k.bottom - kh * 0.25f, k.right - kw * 0.3f, k.bottom - kh * 0.25f, paint)
    }

    private const val LOOP_START = -70f
    private const val LOOP_SWEEP = 290f
    private const val LOOP_POINTS = 48
}

/** What Enter does in the box you are in. */
enum class EnterLook { NEW_LINE, SEARCH, GO, SEND, NEXT, DONE }
