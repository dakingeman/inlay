package com.example.gridime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.view.View
import android.view.animation.AnimationUtils
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * One last thing (20A, Emre's own idea): the pointer of Inlay for Windows brings in a note from outside the page, puts it down
 * and leaves, and the light behind it all becomes the one of Inlay for Windows ([WindowsLight]).
 *
 * It moves as a hand moves a mouse, and the note as Windows moves a window: whole from the first moment, held by its bar at
 * one spot, exactly as fast as the pointer. Everything follows one clock from the first picture on, so a slow device leaves
 * pictures out and never falls behind. It plays once; whoever comes back to the page finds the note where it was put.
 */
@SuppressLint("ViewConstructor")
class NoteHero(context: Context) : Hero(context) {
    private val note = NoteView(context); private var t0 = 0L; private var put = false
    init { addView(note); clipToOutline = false }
    override fun wants(w: Float): Float = note.fit(w * dp, 9999f * dp, page.grid).let { note.high / dp }
    override fun onMeasure(w: Int, h: Int) { val W = MeasureSpec.getSize(w); val H = MeasureSpec.getSize(h); setMeasuredDimension(W, H); note.fit(W.toFloat(), H.toFloat(), page.grid); note.measure(MeasureSpec.makeMeasureSpec(note.wide, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(note.high, MeasureSpec.EXACTLY)) }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { val x = if (page.grid.tall) 0 else (width - note.wide) / 2; val y = (height - note.high) / 2; note.layout(x, y, x + note.wide, y + note.high) }

    override fun start(still: Boolean) { put = put || still; t0 = 0L;
        if (put) WindowsLight.come(now, now = true) else { t0 = AnimationUtils.currentAnimationTimeMillis(); WindowsLight.come(t0 + LANDS - LIGHT_FIRST) }; page.ground.invalidate(); invalidate() }
    /** However far it got: the next page has its own light. A note that has landed is put down for good. */
    override fun stop() { super.stop(); if (msForCheck >= LANDS) put = true; WindowsLight.go(); t0 = 0L }

    /** Where the pointer holds the note, and where it comes from and goes to: outside the page, a little lower, never over the buttons. */
    private fun grip() = PointF(note.left + (note.wide * GRIP).roundToInt().toFloat(), note.top + (note.bar * .52f).roundToInt().toFloat())
    private val outside get() = page.width - left.toFloat()
    /** How far it may come in below its place, and how much its way may bend: where there is little room above the buttons, less of both. */
    private val room get() = max(page.height - page.bar.height - top - note.bottom - note.b * .5f, 0f)
    private val across get() = outside + note.b * 2.2f - note.left
    private val bend get() = min(.055f, room * .6f / (across * 1.15f))
    private fun from(g: PointF) = PointF(g.x + across, g.y + min(note.high * .28f, max(room - across * bend * 1.15f, 0f)))
    private fun away(g: PointF) = PointF(outside + note.b * 1.5f, g.y + note.high * .30f)
    /** The pointer at [ms] since the start. */
    internal fun pointer(ms: Long): PointF { val g = grip(); return if (ms < LETS_GO + REST) hand(ms, SETS_OFF, BRINGS, from(g), g, .962f, -bend, .012f) else hand(ms, LETS_GO + REST, LEAVES, g, away(g), .97f, -.07f, -.015f) }
    /** 1 while it holds the note; let go, Inlay's key comes back up softly. */
    private fun held(ms: Long) = if (ms < LETS_GO) 1f else 1 - land((ms - LETS_GO) / 450f)
    internal val msForCheck: Long get() = if (t0 == 0L) -1L else AnimationUtils.currentAnimationTimeMillis() - t0
    internal fun noteAt(ms: Long): PointF { if (put || ms >= LANDS) return PointF(note.left.toFloat(), note.top.toFloat()); val p = pointer(ms); val g = grip(); return PointF(note.left + (p.x - g.x).roundToInt().toFloat(), note.top + (p.y - g.y).roundToInt().toFloat()) }
    internal val noteForCheck get() = note

    override fun dispatchDraw(c: Canvas) { val ms = if (put || t0 == 0L) DONE else AnimationUtils.currentAnimationTimeMillis() - t0
        if (ms < SETS_OFF) return again()
        if (ms < DONE && c.isHardwareAccelerated && note.layerType == View.LAYER_TYPE_NONE) post { note.setLayerType(View.LAYER_TYPE_HARDWARE, null) }          // on its way it is one ready picture, so a weak device only moves it
        val at = noteAt(ms); val lifted = if (ms < LETS_GO) 1f else 1 - land((ms - LETS_GO) / 220f)
        val s = c.save(); c.translate(at.x - note.left, at.y - note.top); note.shadow(c, lifted); super.dispatchDraw(c); c.restoreToCount(s)
        if (ms >= DONE) { if (!put && t0 != 0L) { put = true; post { note.setLayerType(View.LAYER_TYPE_NONE, null) } }; return }
        val p = pointer(ms); arrow(c, p.x.roundToInt().toFloat(), p.y.roundToInt().toFloat(), held(ms)); again() }

    /** Windows' own arrow with Inlay's key beside it, as large beside a window as on a real PC. [down]: 1 while the button is held. */
    private fun arrow(c: Canvas, x: Float, y: Float, down: Float) { val k = note.bar * ARROW; val edge = max(1f, (1.25f * k).roundToInt().toFloat()); val box = 40 * k
        val side = box * Design.PC_KEY_SIDE * (1 - .18f * down); val mid = box * Design.PC_KEY_AT; val r = side * Design.PC_KEY_ROUND; val l = x + mid - side / 2; val t = y + mid - side / 2
        p.shader = null; p.style = Paint.Style.FILL; p.color = Color.BLACK; c.drawRoundRect(l - edge, t - edge, l + side + edge, t + side + edge, r + edge, r + edge, p); p.color = mix(SettingsStyle.accent, Color.BLACK, .22f * down); c.drawRoundRect(l, t, l + side, t + side, r, r, p)
        shape.rewind(); SHAPE.forEachIndexed { i, (a, b) -> if (i == 0) shape.moveTo(x + a * k, y + b * k) else shape.lineTo(x + a * k, y + b * k) }; shape.close()
        p.strokeJoin = Paint.Join.ROUND; p.style = Paint.Style.STROKE; p.strokeWidth = 2 * edge; p.color = Color.BLACK; c.drawPath(shape, p); p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawPath(shape, p) }
    private val shape = Path()

    internal companion object {
        const val TITLE = "One last thing"
        /** The timetable, in ms: a moment to read the words, one reach, the hand stops, lets go, rests, leaves. */
        const val SETS_OFF = 850L; const val BRINGS = 1150L; const val LANDS = SETS_OFF + BRINGS; const val LETS_GO = LANDS + 130; const val REST = 270L; const val LEAVES = 820L; const val DONE = LETS_GO + REST + LEAVES
        /** The light sets off this long before the note has landed, on its last, slow bit. */ const val LIGHT_FIRST = 90L
        private const val GRIP = .36f; /** The arrow is .63 of a window's bar high (measured on a real PC). */ private const val ARROW = .63f / 26.4f
        private val SHAPE = listOf(0f to 0f, 0f to 23f, 5.6f to 18f, 9.4f to 26.4f, 13.6f to 24.4f, 9.9f to 16.4f, 17f to 16f)
        /** Starts and stops without a jerk. */
        private fun calm(v: Float): Float { val x = v.coerceIn(0f, 1f); return x * x * x * (x * (6 * x - 15) + 10) }
        private fun land(v: Float): Float { val x = 1 - v.coerceIn(0f, 1f); return 1 - x * x * x }
        /**
         * How a hand moves a pointer (the launch film's rules): one quick reach that lands a little short of the goal ([reach]
         * of the way), and a small correction that begins before the reach is over. Fastest a bit before the middle, on a
         * slight curve ([bow]), and a hair beside the line ([miss]) until the correction takes that out. It ends exactly on [b].
         */
        fun hand(ms: Long, from: Long, takes: Long, a: PointF, b: PointF, reach: Float, bow: Float, miss: Float): PointF { val t = (ms - from) / takes.toFloat(); val dx = b.x - a.x; val dy = b.y - a.y
            val one = calm(1 - (1 - (t / .74f).coerceIn(0f, 1f)).pow(1.22f)); val two = calm((t - .60f) / .40f); val f = reach * one + (1 - reach) * two; val side = bow * 4 * one * (1 - one) * (1.25f - .5f * one) + miss * (one - two)
            return PointF(a.x + dx * f - dy * side, a.y + dy * f + dx * side) }
    }
}

/**
 * The note: a window as Windows draws one, with a notepad's sign, and the few words it was brought in for. Everything in it is
 * measured in one size, that of its lines ([b], in pixels), so it is the same note on every screen; where that would get too
 * small to read, its headline takes two lines and the whole note gets narrower and larger instead.
 */
@SuppressLint("ViewConstructor")
class NoteView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density; private val sp = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 1f, resources.displayMetrics)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
    var b = 0f; private set; var wide = 0; private set; var high = 0; private set; val bar get() = (BAR * b).roundToInt()
    private var two = false; private val side get() = if (two) SIDE_NARROW else SIDE; private var logo: Lockup? = null; private var logoFor = 0f
    init { contentDescription = "Inlay for Windows. $HEAD ${FACTS.joinToString(". ")}." }
    internal val headForCheck get() = lines(); internal val sizeForCheck get() = b / dp
    private fun type(medium: Boolean, size: Float, colour: Int) = t.apply { typeface = if (medium) SettingsStyle.medium else SettingsStyle.regular; textSize = size; color = colour; letterSpacing = 0f }
    private fun lines() = if (two) listOf("Use Windows with", "your controller.") else listOf(HEAD)
    /** How wide its words are and how high it all is, in parts of [b]. */
    private fun words(): Float { type(true, HEADS * 100, 0); val h = lines().maxOf { t.measureText(it) }; type(false, 100f, 0); return max(h, FACTS.maxOf { t.measureText(it) } + 100 * INDENT) / 100 }
    private fun tall(w: Float) = BAR + side + w * LOGO_HIGH + TO_HEAD + HEADS * CAP + (lines().size - 1) * HEAD_STEP + TO_FACTS + CAP + (FACTS.size - 1) * STEP + side
    /** As large as it can be in this room, and never larger than reads well. Upright it stands under the words, as wide as the page, so its left edge is theirs; on a TV it is read from further away. */
    fun fit(w: Float, h: Float, g: StageGrid) { val most = if (g.tall) MOST_UPRIGHT * sp else MOST * sp * max(1f, g.text / 17f); fun size(): Float { val k = words(); return min(most, min(w / (k + 2 * side), h / tall(k))) }
        two = false; val one = size(); two = true; val other = size(); if (one >= EASY * dp || one >= other) two = false; b = if (two) other else one
        val k = words(); wide = ((k + 2 * side) * b).roundToInt(); high = (tall(k) * b).roundToInt(); val room = k * b
        if (logoFor != room) { logoFor = room; val any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED); var size = room / dp / 5.3f          // the logo ends where the headline ends (letters don't grow quite evenly, so it's measured again)
            repeat(3) { val l = Lockup(context, size, WINDOWS).apply { measure(any, any); layout(0, 0, measuredWidth, measuredHeight) }; logo = l; size *= room / (l.measuredWidth - size * dp * LOGO_AIR) } } }

    override fun onDraw(c: Canvas) { val w = width.toFloat(); val h = height.toFloat(); val r = ROUND * b; val line = StageInk.line(b, EDGE); val top = bar.toFloat()
        // one line all the way round, the bar and the ground inside it, corners parallel
        p.shader = null; p.style = Paint.Style.FILL; p.color = Design.NOTE_EDGE; c.drawRoundRect(0f, 0f, w, h, r, r, p); val k = r - line; path.rewind(); path.addRoundRect(line, line, w - line, h - line, k, k, Path.Direction.CW); p.color = Design.NOTE_GROUND; c.drawPath(path, p)
        path.rewind(); path.addRoundRect(line, line, w - line, top, floatArrayOf(k, k, k, k, 0f, 0f, 0f, 0f), Path.Direction.CW); p.color = Design.NOTE_BAR; c.drawPath(path, p)
        val mid = (line + top) / 2; pad(c, (EDGES * b).roundToInt().toFloat(), mid); val name = max(NAME * b, 12 * dp); type(true, name, Design.NOTE_NAME); c.drawText("Notes", (EDGES * b).roundToInt() + 1.18f * b, (mid + CAP / 2 * name).roundToInt().toFloat(), t); signs(c, w, mid)
        val x = side * b; val room = w - 2 * x; var y = top + side * b
        logo?.let { val s = c.save(); val lh = it.measuredHeight / .96f; c.translate(x, (y - lh * LOGO_TOP).roundToInt().toFloat()); it.draw(c); c.restoreToCount(s) }; y += room * LOGO_HIGH + (TO_HEAD + HEADS * CAP) * b
        type(true, HEADS * b, Design.TEXT_PRIMARY); lines().forEachIndexed { i, s -> if (i > 0) y += HEAD_STEP * b; c.drawText(s, x, y.roundToInt().toFloat(), t) }; y += (TO_FACTS + CAP) * b
        val key = (KEY * b).roundToInt().toFloat(); for (s in FACTS) { val base = y.roundToInt().toFloat(); val ky = (base - (X_HIGH * b + key) / 2).roundToInt().toFloat(); p.style = Paint.Style.FILL; p.color = SettingsStyle.accent; val kx = x.roundToInt().toFloat(); c.drawRoundRect(kx, ky, kx + key, ky + key, key * .27f, key * .27f, p)
            type(false, b, Design.NOTE_TEXT); c.drawText(s, x + INDENT * b, base, t); y += STEP * b } }
    private val path = Path()
    /** A notepad: a sheet with two lines on it, bound along the top. */
    private fun pad(c: Canvas, x: Float, mid: Float) { val w = (.76f * b).roundToInt(); val h = (.90f * b).roundToInt(); val y = (mid - h / 2f).roundToInt().toFloat(); val r = .15f * b; val s = c.save(); path.rewind(); path.addRoundRect(x, y, x + w, y + h, r, r, Path.Direction.CW); p.style = Paint.Style.FILL
        p.color = Design.NOTE_PAPER; c.drawPath(path, p); val bind = (.25f * b).roundToInt(); path.rewind(); path.addRoundRect(x, y, x + w, y + bind, floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW); p.color = Design.NOTE_BINDING; c.drawPath(path, p)
        val thick = StageInk.line(b, .075f); val side = (.16f * b).roundToInt(); val free = h - bind; p.color = Design.NOTE_LINES; for (i in 1..2) { val ly = (y + bind + free * i / 3f - thick / 2 + (if (i == 1) 0f else .02f * b)).roundToInt().toFloat(); c.drawRect(x + side, ly, x + w - side - (if (i == 2) (.14f * b).roundToInt() else 0), ly + thick, p) }; c.restoreToCount(s) }
    /** Smaller, larger, close. */
    private fun signs(c: Canvas, w: Float, mid: Float) { val line = StageInk.line(b, EDGE); val half = if (line.toInt() % 2 == 1) .5f else 0f; val s = (.25f * b).roundToInt().toFloat(); val y = mid.roundToInt() + half; p.style = Paint.Style.STROKE; p.strokeWidth = line; p.strokeCap = Paint.Cap.BUTT; p.color = Design.NOTE_SIGNS
        var x = (w - (EDGES + .25f + 2 * APART) * b).roundToInt() + half; c.drawLine(x - s, y, x + s, y, p); x += (APART * b).roundToInt(); c.drawRect(x - s, y - s, x + s, y + s, p); x += (APART * b).roundToInt(); c.drawLine(x - s, y - s, x + s, y + s, p); c.drawLine(x - s, y + s, x + s, y - s, p) }

    // ---- What it casts on the page: a little wider and deeper while it's in the air. Worked out once, small: it is soft anyway.
    private var rests: Bitmap? = null; private var flies: Bitmap? = null; private var cast = 0
    private fun shade(soft: Float): Bitmap { val out = soft * b * 3; val m = Bitmap.createBitmap(((wide + 2 * out) / SMALL).roundToInt(), ((high + 2 * out) / SMALL).roundToInt(), Bitmap.Config.ALPHA_8); val q = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(max(soft * b / SMALL * 1.7f, 1f), BlurMaskFilter.Blur.NORMAL) }
        Canvas(m).drawRoundRect(out / SMALL, out / SMALL, m.width - out / SMALL, m.height - out / SMALL, ROUND * b / SMALL, ROUND * b / SMALL, q); return m }
    /** Its shadow where it stands; [lifted]: 1 in the air, 0 put down. */
    fun shadow(c: Canvas, lifted: Float) { if (cast != wide) { cast = wide; rests = shade(SOFT); flies = shade(SOFT_UP) }
        for ((m, soft, low, a) in listOf(Cast(rests!!, SOFT, .44f, .45f * (1 - lifted)), Cast(flies!!, SOFT_UP, .94f, .60f * lifted))) { if (a <= 0f) continue; val out = soft * b * 3; p.style = Paint.Style.FILL; p.isFilterBitmap = true; p.color = Contrast.withAlpha(Color.BLACK, (255 * a).roundToInt()); q.set(left - out, top - out + low * b, right + out, bottom + out + low * b); c.drawBitmap(m, null, q, p) } }
    private data class Cast(val m: Bitmap, val soft: Float, val low: Float, val a: Float); private val q = RectF()

    internal companion object {
        const val WINDOWS = "for Windows"; const val HEAD = "Use Windows with your controller."
        /** Three things the Windows app does (each checked in it), no more. */
        val FACTS = listOf("Point, click and scroll", "Type with the same keyboard", "Move and switch windows")
        /** The largest its lines get (sp), and from which size on one long headline is easy enough to read (dp). */ const val MOST = 16f; const val MOST_UPRIGHT = 18f; const val EASY = 13.6f
        // everything else in parts of a line's size, from the approved sketch: distances are between what you see, not between boxes
        const val BAR = 1.62f; const val NAME = .74f; const val SIDE = 1.75f; const val SIDE_NARROW = 1.45f; const val EDGES = .96f; const val HEADS = 1.2f; const val CAP = .71f; const val X_HIGH = .52f; const val HEAD_STEP = 1.55f; const val TO_HEAD = 1.55f; const val TO_FACTS = 1.35f; const val STEP = 1.72f; const val INDENT = 1.05f; const val KEY = .44f
        const val ROUND = .44f; const val EDGE = .065f; const val APART = 1.85f; const val SOFT = .69f; const val SOFT_UP = 1.25f; const val SMALL = 4f
        /** The logo in its own height: where its keys begin, and the empty bit after its cursor; and how high it looks for its width. */ const val LOGO_TOP = .228f; const val LOGO_AIR = .093f; const val LOGO_HIGH = .0915f
    }
}
