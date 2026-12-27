package com.example.gridime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Inlay for Windows, in the Windows app's own approved pictures (its P18 set): a desktop with a window, a pointer and
 * the keyboard over them, and what you hold beside it. It is one evening on the sofa: the stick moves the pointer, a
 * button clicks the search box, the keyboard writes, Enter finds it, and a last click plays it. Only shown once people can get the Windows app ([WhatsNew.WINDOWS]).
 */
@SuppressLint("ViewConstructor")
class PcHero(context: Context, s: KeyboardSettings, name: Float, room: Float) : Hero(context) {
    override val hands = DevicePictureView(context).apply { bare = true }; override val holds get() = DeviceKind.CONTROLLER; private val logo = Lockup(context, name, "for Windows", room); override val sign get() = logo
    private val board = BoardHero(context, s.copy(showHints = false, split = false, twoStick = false, leanKeys = false, toneIndex = 0)); private val t = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glass = RectF(); /** Inlay's own window: a wide, low panel with the keys an even way in from its edge. */ private val panel = RectF(); private val win = RectF(); private val find = RectF(); private var u = 1f
    private var still = true; private var typed = 0; private var clicked = false; private var upAt = 0L; private var downAt = 0L; private var open = false; private var playAt = 0L; private var overAt = 0L
    /** The pointer: where from, where to, since when; and its last click. */
    private var fromX = 0f; private var fromY = 0f; private var toX = 0f; private var toY = 0f; private var goesAt = 0L; private var goes = 1L; private var tapAt = 0L; private var hideAt = 0L; /** The keyboard is about to open: Inlay's key goes first, as in the Windows app. */ private var offAt = 0L
    init { board.inPanel = true; addView(board) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); board.page = page }
    override fun start(still: Boolean) { this.still = still; board.toLetter("g"); if (still) { open = true; clicked = true; typed = WORDS.length; return invalidate() }; logo.write(); after(700) { play() } }
    private fun go(x: Float, y: Float, ms: Long) { fromX = toX; fromY = toY; toX = x; toY = y; goesAt = now; goes = ms; hideAt = 0L; after(ms) { rest() }; invalidate() }
    /** The left stick, as in the Windows app: it points where the pointer goes, and leans as far as the pointer is quick. */
    private fun lean(dx: Float, dy: Float, much: Float) { val m = hypot(dx, dy); if (m > 0f) hands.stickPush = mapOf("LS" to PointF(dx / m * much, dy / m * much)) }
    private fun rest() { hands.stickPush = emptyMap() }
    /** On the keyboard the D-pad goes from key to key, as most people do it. */
    private fun step(dx: Float, dy: Float) { hands.held = setOf(if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) (if (dx > 0) "Dright" else "Dleft") else if (dy > 0) "Ddown" else "Dup") }
    private fun tap() { hands.flash("A"); tapAt = now; invalidate() }
    private fun play() { if (playAt > 0L) overAt = now; clicked = false; typed = 0; open = false; offAt = 0L; board.toLetter("g"); toX = glass.right - 150 * u; toY = glass.bottom - 170 * u
        go(find.left + 330 * u, find.centerY(), MOVE); after(MOVE + 200) { tap() }; after(MOVE + 380) { clicked = true; offAt = now; invalidate() }; after(MOVE + 380 + KEY_OFF) { open = true; downAt = 0L; upAt = now; hideAt = now + 240; board.kb.lightUp(); invalidate() }; after(MOVE + 1100) { type(0) } }
    /** Enter finds it, the keyboard has done its job, and the stick has the pointer again. */
    private fun found() { hands.flash("START"); after(160) { downAt = now; invalidate() }; after(160 + BACK) { val q = card(0); go(q.centerX(), q.centerY(), MOVE - 300) }; after(MOVE + 550) { tap() }; after(MOVE + 730) { playAt = now; overAt = 0L; hideAt = now + 200; open = false; invalidate() }; after(MOVE + 5200) { play() } }
    /** Walks to each letter as a hand would, a key at a time. */
    private fun type(i: Int) { if (i == WORDS.length) return after(500) { found() }; val ch = WORDS[i]
        if (ch == ' ') { hands.flash("Y"); typed++; invalidate(); return after(150) { type(i + 1) } }
        val was = board.at(); if (board.kb.stepTowards("$ch") == false) { val to = board.at(); step(to.x - was.x, to.y - was.y); return after(STEP) { type(i) } }; hands.held = emptySet()
        after(40) { hands.flash("A"); board.kb.pressSelected(); typed++; invalidate(); after(120) { type(i + 1) } } }
    override fun onMeasure(w: Int, h: Int) { val W = MeasureSpec.getSize(w).toFloat(); val H = MeasureSpec.getSize(h).toFloat(); setMeasuredDimension(W.toInt(), H.toInt()); val gw = min(W, H * SHAPE); val gh = gw / SHAPE; // it stands on the same line as what you hold beside it
        val top = if (page.grid.tall) (H - gh) / 2 else H - gh; glass.set((W - gw) / 2, top, (W + gw) / 2, top + gh); u = gw / 1020f
        win.set(glass.left + 50 * u, glass.top + 34 * u, glass.right - 50 * u, glass.top + 380 * u); find.set(win.left + 112 * u, win.top + 78 * u, win.right - 28 * u, win.top + 154 * u)
        val bw = (KEYS * u).roundToInt(); board.measure(MeasureSpec.makeMeasureSpec(bw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((board.wants(bw / dp) * dp).roundToInt(), MeasureSpec.EXACTLY)) }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { val x = (glass.centerX() - board.measuredWidth / 2).roundToInt(); val y = (glass.bottom - (70 + 15 + AIR) * u - board.measuredHeight).roundToInt(); board.layout(x, y, x + board.measuredWidth, y + board.measuredHeight); panel.set(x - AIR * u, y - AIR * u, x + board.measuredWidth + AIR * u, y + board.measuredHeight + AIR * u); StageInk.snap(panel) }
    /** The keyboard comes in as light, where it stays. */
    private fun shows() = if (!open) 0f else if (still) 1f else if (downAt > 0L) 1 - eased(downAt, 160) else eased(upAt, 160)
    /** How much of Inlay's key there is beside the pointer: gone before the keyboard comes, and back, growing the last bit, once the keyboard has gone and the pointer moves again. */
    private fun key() = if (open) (if (downAt == 0L) 0f else eased(downAt + BACK, 160)) else if (offAt > 0L && !open && playAt < offAt) 1 - ((now - offAt) / KEY_OFF.toFloat()).coerceIn(0f, 1f) else 1f
    internal val showsForCheck get() = shows(); internal val keyForCheck get() = key()
    override fun drawChild(c: Canvas, v: View, time: Long): Boolean { val f = shows(); if (f <= 0f) return false; if (f >= 1f) return keyboard(c) { super.drawChild(c, v, time) }; val s = c.saveLayerAlpha(panel.left, panel.top, panel.right, panel.bottom, (255 * f).roundToInt()); val m = keyboard(c) { super.drawChild(c, v, time) }; c.restoreToCount(s); again(); return m }

    /** The keyboard's window, with [keys] in it: one ground, round corners that run even with the keys', one edge. */
    private fun keyboard(c: Canvas, keys: () -> Boolean): Boolean { val r = 22 * u; val s = c.save(); c.clipPath(Path().apply { addRoundRect(panel, r, r, Path.Direction.CW) }); box(c, panel.left, panel.top, panel.right, panel.bottom, 0f, Palette.tones[0].background); val m = keys(); c.restoreToCount(s); val w = StageInk.line(u, 2.4f); ring(c, RectF(panel).apply { inset(w / 2, w / 2) }, r - w / 2, w, Design.PC_EDGE); return m }
    private fun box(c: Canvas, l: Float, t: Float, r: Float, b: Float, round: Float, colour: Int) { p.shader = null; p.style = Paint.Style.FILL; p.color = colour; c.drawRoundRect(l, t, r, b, round, round, p) }
    private fun ring(c: Canvas, q: RectF, round: Float, w: Float, colour: Int) { p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = w; p.color = colour; c.drawRoundRect(q, round, round, p) }
    private fun words(c: Canvas, s: String, x: Float, y: Float, size: Float, colour: Int, medium: Boolean = false): Float { t.typeface = if (medium) SettingsStyle.medium else SettingsStyle.regular; t.textSize = size; t.color = colour; c.drawText(s, x, y - (t.ascent() + t.descent()) / 2, t); return x + t.measureText(s) }
    override fun onDraw(c: Canvas) { val r = 26 * u; val inside = Path().apply { addRoundRect(glass, r, r, Path.Direction.CW) }; val sv = c.save(); c.clipPath(inside)
        // the desktop: two soft lights in the brand's blue-green and blue
        p.style = Paint.Style.FILL; p.shader = null; p.color = Design.PC_WALL; c.drawRect(glass, p)
        fun light(x: Float, y: Float, reach: Float, colour: Int) { p.shader = RadialGradient(x, y, reach, colour, Color.TRANSPARENT, Shader.TileMode.CLAMP); c.drawRect(glass, p) }
        light(glass.left + 180 * u, glass.top + 90 * u, 480 * u, Design.PC_WALL_TEAL); light(glass.right - 60 * u, glass.bottom - 130 * u, 520 * u, Design.PC_WALL_BLUE); p.shader = null
        window(c); video(c); bar(c); c.restoreToCount(sv); ring(c, RectF(glass).apply { inset(u, u) }, r, maxOf(2 * u, dp), Design.PC_EDGE) }
    private fun window(c: Canvas) { val round = 14 * u; box(c, win.left, win.top, win.right, win.bottom, round, Design.PC_WINDOW)
        val s = c.save(); c.clipPath(Path().apply { addRoundRect(win, round, round, Path.Direction.CW) }); box(c, win.left, win.top, win.right, win.top + 52 * u, 0f, Design.PC_WINDOW_TOP); box(c, win.left + 14 * u, win.top + 12 * u, win.left + 152 * u, win.top + 70 * u, 10 * u, Design.PC_WINDOW); c.restoreToCount(s)
        ring(c, win, round, Design.STROKE_HAIRLINE * dp, Design.PC_LINE); val cy = win.top + 33 * u; box(c, win.left + 30 * u, cy - 9 * u, win.left + 48 * u, cy + 9 * u, 5 * u, Design.PC_ORANGE); words(c, "Videos", win.left + 58 * u, cy, 22 * u, Design.TEXT_PRIMARY, true)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Design.STROKE_PC * u; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Design.TEXT_SECONDARY }; val y = win.top + 27 * u; var x = win.right - 142 * u
        c.drawLine(x - 6 * u, y, x + 6 * u, y, line); x += 57 * u; c.drawRoundRect(x - 5.5f * u, y - 5.5f * u, x + 5.5f * u, y + 5.5f * u, 2 * u, 2 * u, line); x += 57 * u; c.drawLine(x - 5.5f * u, y - 5.5f * u, x + 5.5f * u, y + 5.5f * u, line); c.drawLine(x - 5.5f * u, y + 5.5f * u, x + 5.5f * u, y - 5.5f * u, line)
        // the search box: found, clicked, written in
        val fy = find.centerY(); p.style = Paint.Style.FILL; p.color = Design.PC_ORANGE; c.drawCircle(win.left + 62 * u, fy, 33 * u, p); p.color = Color.WHITE; c.drawPath(Path().apply { moveTo(win.left + 54 * u, fy - 11 * u); lineTo(win.left + 73 * u, fy); lineTo(win.left + 54 * u, fy + 11 * u); close() }, p)
        val on = clicked; box(c, find.left, find.top, find.right, find.bottom, find.height() / 2, Design.PC_WELL); ring(c, find, find.height() / 2, (if (on) 2.6f else 1.4f) * u, if (on) Design.PC_FOCUS else Design.PC_LINE)
        val gx = find.left + 40 * u; line.strokeWidth = Design.STROKE_PC * 1.6f * u; c.drawCircle(gx, fy - 2 * u, 10 * u, line); c.drawLine(gx + 7 * u, fy + 5 * u, gx + 14 * u, fy + 12 * u, line); val tx = find.left + 74 * u
        if (!on) words(c, "Search", tx, fy, 34 * u, Design.TEXT_SECONDARY) else { val e = words(c, WORDS.take(typed), tx, fy, 36 * u, Design.TEXT_PRIMARY, true); box(c, e + 4 * u, fy - 21 * u, e + 8 * u, fy + 21 * u, 0f, SettingsStyle.accent) }
        for (i in 0..3) { val q = card(i); val cw = q.width(); val k = c.save(); c.clipPath(Path().apply { addRoundRect(q, 9 * u, 9 * u, Path.Direction.CW) }); p.style = Paint.Style.FILL; p.color = Design.PC_CARDS[i].first; c.drawRect(q, p); p.color = Design.PC_CARDS[i].second
            when (i) { 0 -> c.drawOval(q.left - cw * .2f, q.top + 36 * u, q.right + cw * .3f, q.bottom + 90 * u, p); 1 -> { c.drawCircle(q.centerX() - 24 * u, q.centerY() - 2 * u, 13 * u, p); c.drawCircle(q.centerX() + 24 * u, q.centerY() - 2 * u, 13 * u, p) }
                2 -> { c.rotate(16f, q.centerX(), q.centerY()); c.drawRoundRect(q.centerX() - 20 * u, q.centerY() - 20 * u, q.centerX() + 20 * u, q.centerY() + 20 * u, 6 * u, 6 * u, p) }; else -> c.drawCircle(q.left + cw * .62f, q.centerY() - 5 * u, 22 * u, p) }; c.restoreToCount(k) } }
    private fun card(i: Int): RectF { val cw = (win.width() - 56 * u - 3 * 20 * u) / 4; val l = win.left + 28 * u + i * (cw + 20 * u); return RectF(l, win.top + 180 * u, l + cw, win.top + 292 * u) }
    /** The video, over the page it was found on: the same picture as on its card, and a line that moves on. */
    private fun video(c: Canvas) { if (playAt == 0L) return; val f = eased(playAt, 180) * if (overAt > 0L) 1 - eased(overAt, 180) else 1f; if (f <= 0f) return; if (f < 1f) again()
        val q = RectF(win.left, win.top + 52 * u, win.right, win.bottom); val round = 14 * u; val s = c.saveLayerAlpha(win.left, win.top, win.right, win.bottom, (255 * f).roundToInt()); c.clipPath(Path().apply { addRoundRect(win, round, round, Path.Direction.CW) }); c.clipRect(q)
        p.shader = null; p.style = Paint.Style.FILL; p.color = Design.PC_CARDS[0].first; c.drawRect(q, p); p.color = Design.PC_CARDS[0].second; c.drawOval(q.left - q.width() * .2f, q.top + q.height() * .46f, q.right + q.width() * .3f, q.bottom + q.height() * .8f, p)
        p.color = Design.PC_WINDOW_TOP; c.drawRect(q.left, q.bottom - 62 * u, q.right, q.bottom, p); val y = q.bottom - 31 * u; box(c, q.left + 28 * u, y - 11 * u, q.left + 35 * u, y + 11 * u, 2 * u, Color.WHITE); box(c, q.left + 41 * u, y - 11 * u, q.left + 48 * u, y + 11 * u, 2 * u, Color.WHITE)
        val l = q.left + 78 * u; val r = q.right - 28 * u; box(c, l, y - 3 * u, r, y + 3 * u, 3 * u, Design.STAGE_TILE_KEY); val at = l + (r - l) * (.04f + (now - playAt) / 60000f); box(c, l, y - 3 * u, at, y + 3 * u, 3 * u, Design.PC_ORANGE); p.color = Design.PC_ORANGE; c.drawCircle(at, y, 8 * u, p); c.restoreToCount(s); if (overAt == 0L) again() }
    /** The bar along the bottom, as in the approved pictures: Start, Search, and five apps, one of them open. */
    private fun bar(c: Canvas) { val top = glass.bottom - 70 * u; box(c, glass.left, top, glass.right, glass.bottom, 0f, Design.PC_BAR); p.color = Design.PC_LINE; c.drawRect(glass.left, top, glass.right, top + dp, p); val y = (top + glass.bottom) / 2; var x = glass.centerX() - 252 * u
        for (i in 0..3) { val a = x - 12 * u + i % 2 * 12.8f * u; val b = y - 12 * u + i / 2 * 12.8f * u; box(c, a, b, a + 11.2f * u, b + 11.2f * u, 2 * u, Design.PC_START) }
        x += 38 * u; box(c, x, y - 22 * u, x + 182 * u, y + 22 * u, 22 * u, Design.PC_PILL); val l = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Design.STROKE_PC * u; strokeCap = Paint.Cap.ROUND; color = Design.TEXT_SECONDARY }; c.drawCircle(x + 25 * u, y - u, 6.5f * u, l); c.drawLine(x + 30 * u, y + 4 * u, x + 34 * u, y + 8 * u, l)
        x += 182 * u + 37 * u; Design.PC_APPS.forEachIndexed { i, k -> if (i == 1) { box(c, x - 24 * u, y - 24 * u, x + 24 * u, y + 24 * u, 8 * u, Design.PC_PILL); box(c, x - 7 * u, y + 19 * u, x + 7 * u, y + 22.4f * u, 2 * u, Design.PC_START) }; box(c, x - 14.5f * u, y - 14.5f * u, x + 14.5f * u, y + 14.5f * u, 7 * u, k); x += 61 * u } }
    /** Where the pointer is right now. */
    internal fun pointer(): PointF { val f = eased(goesAt, goes); return PointF(fromX + (toX - fromX) * f, fromY + (toY - fromY) * f) }
    /** The pointer goes in one calm line, clicks, and is gone while you type or watch. */
    override fun dispatchDraw(c: Canvas) { super.dispatchDraw(c); if (still || goesAt == 0L) return; val gone = if (hideAt == 0L) 1f else 1 - ((now - hideAt) / 200f).coerceIn(0f, 1f); if (gone <= 0f) return; if (now - goesAt < goes) { val t = (now - goesAt) / goes.toFloat(); lean(toX - fromX, toY - fromY, (4 * t * (1 - t)).coerceIn(.15f, 1f)) }; val at = pointer(); val x = at.x; val y = at.y; val k = 2.1f * u; val a = (255 * gone).roundToInt()
        val ring = ((now - tapAt) / 380f).coerceIn(0f, 1f); if (tapAt > goesAt && ring < 1f) { p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = StageInk.line(u, Design.STROKE_PC); p.color = Contrast.withAlpha(Color.WHITE, (230 * (1 - ring)).roundToInt()); c.drawCircle(x, y, 26 * u * (.4f + .6f * ring), p) }
        val edge = maxOf(1f, (BOX * k / 32).roundToInt().toFloat())
        // Inlay's own key beside the pointer: it says the controller has the mouse, and it goes down with every click (the Windows app's lit key, W21)
        val down = if (tapAt > 0L && now - tapAt < 170) 1f - .18f * sin(PI * (now - tapAt) / 170).toFloat() else 1f; val own = (a * key()).roundToInt(); val side = (BOX * k * Design.PC_KEY_SIDE * down * (if (open) .8f + .2f * key() else 1f)).roundToInt().toFloat(); val kx = (x + BOX * k * Design.PC_KEY_AT - side / 2).roundToInt().toFloat(); val ky = (y + BOX * k * Design.PC_KEY_AT - side / 2).roundToInt().toFloat(); val kr = side * Design.PC_KEY_ROUND
        if (own > 0) { p.shader = null; p.style = Paint.Style.FILL; p.color = Contrast.withAlpha(Color.BLACK, own); c.drawRoundRect(kx - edge, ky - edge, kx + side + edge, ky + side + edge, kr + edge, kr + edge, p); p.color = Contrast.withAlpha(mix(SettingsStyle.accent, Color.BLACK, (1 - down) * 1.2f), own); c.drawRoundRect(kx, ky, kx + side, ky + side, kr, kr, p) }
        val arrow = Path().apply { moveTo(x, y); lineTo(x, y + 23 * k); lineTo(x + 5.6f * k, y + 18 * k); lineTo(x + 9.4f * k, y + 26.4f * k); lineTo(x + 13.6f * k, y + 24.4f * k); lineTo(x + 9.9f * k, y + 16.4f * k); lineTo(x + 17 * k, y + 16 * k); close() }
        p.shader = null; p.strokeJoin = Paint.Join.ROUND; p.style = Paint.Style.STROKE; p.strokeWidth = 2 * edge; p.color = Contrast.withAlpha(Color.BLACK, a); c.drawPath(arrow, p); p.style = Paint.Style.FILL; p.color = Contrast.withAlpha(Color.WHITE, a); c.drawPath(arrow, p); again() }
    private companion object { const val WORDS = "elden ring"; const val SHAPE = 1020f / 676f; const val MOVE = 1300L; const val STEP = 75L; const val KEY_OFF = 120L; /** From the keyboard going to the pointer moving on. */ const val BACK = 490L; /** The keyboard, as wide on its screen as on a real PC, and the room round its keys. */ const val KEYS = 776; const val AIR = 8; /** The pointer's box, in the arrow's own units. */ const val BOX = 40f }
}
