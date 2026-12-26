package com.example.gridime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * What the pictured screen acts out: the highlight running along the keys while a direction is held, or the text cursor
 * walking through a line. It keeps the keyboard's own timing: one step at once, [delay], then a step every [every] ms, which
 * gently shortens. There and back twice, then it rests; changing the setting plays it again.
 */
class ScreenDemo(val what: What, val delay: Long, val every: Long, val by: String, /** A small screen (an upright handheld's): fewer, bigger shapes, or they turn into specks. */ val small: Boolean = false) {
    enum class What { KEYS, LETTERS, WORDS, ENDS }

    internal val line = if (small) SHORT_LINE else LINE
    private val stops: List<Int> = when (what) {
        What.KEYS -> MiniInlay.rows(small)[0].indices.toList()
        What.LETTERS -> (0..line.length).toList()
        What.WORDS -> listOf(0) + line.indices.filter { line[it] == ' ' }.map { it + 1 } + line.length
        What.ENDS -> listOf(0, line.length)
    }
    private val steps = stops.size - 1
    /** When each step falls, from the moment the direction is pressed. */
    private val at: List<Long> = buildList { var t = 0L; for (n in 0 until steps) { add(t); t += if (n == 0) delay else max(every / 2, (every * 0.92.pow(n - 1)).toLong()) } }
    private val run = at.last() + LET_GO
    private val lap = run + REST

    /** Where it is [ms] after it began: the stop, the way it's pushed (0: let go), how long until something changes (null: over), and the keys just left with how much light they still hold. */
    class Now(val stop: Int, val way: Int, val next: Long?, val fading: List<Pair<Int, Float>> = emptyList())
    fun now(ms: Long): Now {
        val t = ms - FIRST; if (t < 0) return Now(stops.first(), 0, -t)
        val n = (t / lap).toInt(); if (n >= RUNS) return Now(stops.first(), 0, null)
        val into = t % lap; val done = at.count { it <= into }; val out = n % 2 == 0
        fun stop(i: Int) = stops[if (out) i else steps - i]
        // Light, not movement: the highlight is on the next key at once, and the one it left goes out softly
        val fading = if (what != What.KEYS) emptyList() else (0 until done).filter { into - at[it] < FADE }.map { stop(it) to 1f - (into - at[it]) / FADE.toFloat() }
        val next = at.firstOrNull { it > into } ?: if (into < run) run else lap
        return Now(stop(done), if (into >= run) 0 else if (out) 1 else -1, if (fading.isEmpty()) next - into else min(next - into, FRAME), fading)
    }

    companion object {
        const val LINE = "time to play"
        const val SHORT_LINE = "hi you"
        private const val FIRST = 350L; private const val LET_GO = 160L; private const val REST = 650L; private const val RUNS = 4
        private const val FADE = 160L; private const val FRAME = 16L
    }
}

/**
 * Inlay itself, small, on a pictured screen: the field you type in, and a few thick keys under it with the wide Delete and the
 * space bar. Two quiet groups with air all round, never more: no panel, no frame inside the frame. Drawn in the device pictures'
 * own colours, so it belongs to the device round it. Every part sits on whole pixels, so gaps and keys are exactly equal at any size.
 */
internal object MiniInlay {
    /** Each row's keys, in columns, and fewer still for small screens. */
    private val WIDE = listOf(IntArray(7) { 1 }, intArrayOf(1, 1, 1, 1, 1, 2), intArrayOf(1, 5, 1))
    private val SMALL = listOf(IntArray(5) { 1 }, intArrayOf(1, 1, 1, 2), intArrayOf(1, 3, 1))
    fun rows(small: Boolean) = if (small) SMALL else WIDE
    /** A little air between the letters, so the cursor fits between any two without touching them. */
    private const val SPACING = 0.09f

    // The screen's height, shared out: the same margin above and below, then the field, the space, and the keys take the rest
    private const val MARGIN = 0.12f; private const val FIELD = 0.2f; private const val FIELD_SMALL = 0.23f; private const val SPACE = 0.085f
    private const val GAP = 0.034f; private const val KEY_SHAPE = 1.2f; private const val KEY_SHAPE_SMALL = 1.4f          // a key is a little wider than it's tall, as on the keyboard

    /** Where everything sits on a screen this big. The field and the keys share both edges. */
    class Plan(val field: RectF, val keys: List<List<RectF>>, val text: Float)
    fun plan(s: RectF, small: Boolean): Plan {
        val rows = rows(small); val cols = rows[0].sum(); val h = s.height(); val w = s.width()
        val field = if (small) FIELD_SMALL else FIELD   // an upright screen is small, so its words get a taller field to stay readable
        val gap = max(2f, (h * GAP).roundToInt().toFloat()); val margin = h * MARGIN
        val kh = floor((h * (1 - 2 * MARGIN - field - SPACE) - (rows.size - 1) * gap) / rows.size)
        val kw = floor(min((w - 2 * margin - (cols - 1) * gap) / cols, kh * if (small) KEY_SHAPE_SMALL else KEY_SHAPE))
        val fh = (h * field).roundToInt().toFloat(); val space = (h * SPACE).roundToInt().toFloat()
        val wide = cols * kw + (cols - 1) * gap; val tall = fh + space + rows.size * kh + (rows.size - 1) * gap
        val left = (s.centerX() - wide / 2).roundToInt().toFloat(); val top = (s.centerY() - tall / 2).roundToInt().toFloat()
        val keys = rows.mapIndexed { r, cells -> var c = 0; val y = top + fh + space + r * (kh + gap); cells.map { n -> val x = left + c * (kw + gap); c += n
            RectF(x, y, x + n * kw + (n - 1) * gap, y + kh) } }
        return Plan(RectF(left, top, left + wide, top + fh), keys, fh * if (small) 0.71f else 0.66f)
    }

    fun draw(c: Canvas, demo: ScreenDemo, s: RectF, now: ScreenDemo.Now, accent: Int, dp: Float, p: Paint) {
        val plan = plan(s, demo.small); val keysRun = demo.what == ScreenDemo.What.KEYS
        p.style = Paint.Style.FILL
        val kr = plan.keys[0][0].height() * 0.28f
        p.color = Design.PICTURE_BODY; c.drawRoundRect(plan.field, plan.field.height() / 2, plan.field.height() / 2, p)
        line(c, demo, plan, now, accent, dp, p, !keysRun)
        plan.keys.forEachIndexed { r, row -> row.forEachIndexed { k, key ->
            // Delete and the two beside the space bar are a shade quieter than the letters, as on the keyboard
            val quiet = r == 1 && k == row.lastIndex || r == 2 && k != 1
            val rest = if (quiet) Design.PICTURE_KEY_QUIET else Design.PICTURE_KEY
            p.color = if (!keysRun || r != 0) rest else if (k == now.stop) accent
                else now.fading.firstOrNull { it.first == k }?.let { SettingsStyle.blend(rest, accent, it.second * 0.5f) } ?: rest
            c.drawRoundRect(key, kr, kr, p) } }
    }

    /** The words in the field, with the cursor between their letters. [awake]: the cursor is what this row is about. */
    private fun line(c: Canvas, demo: ScreenDemo, plan: Plan, now: ScreenDemo.Now, accent: Int, dp: Float, p: Paint, awake: Boolean) {
        val box = plan.field
        p.typeface = SettingsStyle.medium; p.letterSpacing = SPACING; p.textSize = plan.text
        val x = box.left + box.height() * 0.5f; val base = box.centerY() - (p.ascent() + p.descent()) / 2
        p.color = if (awake) Design.INK_LIGHT else Design.SECRET_OUTLINE; c.drawText(demo.line, x, base, p)
        val at = if (awake) now.stop else demo.line.length
        // Before the first letter and after the last it stands clear of the word
        val clear = when (at) { 0 -> -dp; demo.line.length -> dp; else -> 0f }
        val cx = (x + p.measureText(demo.line, 0, at) + clear).roundToInt().toFloat(); val cw = max(2f, (Design.STROKE_HAIRLINE * dp).roundToInt().toFloat())
        p.color = if (awake) accent else Design.SECRET_OUTLINE
        val tall = box.height() * 0.32f; c.drawRoundRect(cx - cw / 2, box.centerY() - tall, cx + cw / 2, box.centerY() + tall, cw / 2, cw / 2, p)
        p.letterSpacing = 0f
    }
    /** How much of the field the words take, from edge to edge: they need air too. */
    fun filled(demo: ScreenDemo, plan: Plan): Float { val p = Paint().apply { typeface = SettingsStyle.medium; letterSpacing = SPACING; textSize = plan.text }
        return (plan.field.height() * 0.5f + p.measureText(demo.line)) / plan.field.width() }

    /** The smallest thing the demo is about, on a screen this big: a key's shorter side, or the letters' size. For the check that nothing turns into specks. */
    fun finest(demo: ScreenDemo, s: RectF): Float = plan(s, demo.small).let { if (demo.what == ScreenDemo.What.KEYS) min(it.keys[0][0].width(), it.keys[0][0].height()) else it.text }
}

/**
 * A small TV under the picture, for a device with no screen of its own (a controller, a remote): the same demo, on the same step as
 * the button above it. Drawn as one of the device pictures: their body, their line, their screen. It takes the place of the words
 * there and never needs more room, so nothing moves when it comes or goes.
 */
class DemoScreen(context: android.content.Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF()
    var picture: DevicePictureView? = null
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (HEIGHT * dp).toInt())
    internal val screenForCheck get() = RectF(r)
    internal var draws = 0
    override fun onDraw(c: Canvas) {
        draws++
        val pic = picture ?: return; val demo = pic.demoNow ?: return; val now = pic.stepNow() ?: return
        val line = DevicePictureView.OUTLINE_PX; val bezel = (BEZEL * dp).roundToInt().toFloat(); val stand = STAND * dp
        val h = floor(height - stand - line); val w = floor(min(width - 2 * line, (h - 2 * bezel) * 16 / 9 + 2 * bezel)); val cx = width / 2f
        val body = RectF(floor((width - w) / 2), line, floor((width - w) / 2) + w, h)
        // The stand first, so the TV stands in front of it: a neck that widens, and a flat foot
        val foot = RectF(cx - FOOT * dp, height - line - 3.5f * dp, cx + FOOT * dp, height - line)
        shape(c, Path().apply { moveTo(cx - 6 * dp, body.bottom - 2); lineTo(cx + 6 * dp, body.bottom - 2); lineTo(cx + 8 * dp, foot.centerY()); lineTo(cx - 8 * dp, foot.centerY()); close() }, line)
        shape(c, Path().apply { addRoundRect(foot, foot.height() / 2, foot.height() / 2, Path.Direction.CW) }, line)
        shape(c, Path().apply { addRoundRect(body, ROUND * dp, ROUND * dp, Path.Direction.CW) }, line)
        r.set(body); r.inset(bezel, bezel)
        p.style = Paint.Style.FILL; p.color = Design.PICTURE_SCREEN; val round = ROUND * dp - bezel
        c.drawRoundRect(r, round, round, p)
        MiniInlay.draw(c, demo, r, now, pic.accent, dp, p)
    }
    private fun shape(c: Canvas, path: Path, line: Float) {
        p.style = Paint.Style.FILL; p.color = Design.PICTURE_BODY; c.drawPath(path, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = line; p.strokeJoin = Paint.Join.ROUND; p.color = Design.SECRET_OUTLINE; c.drawPath(path, p)
    }
    private companion object { const val HEIGHT = 90f; const val ROUND = 7f; const val BEZEL = 3f; const val STAND = 8f; const val FOOT = 20f }
}
