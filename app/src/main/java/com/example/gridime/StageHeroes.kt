package com.example.gridime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.Paint
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.KeyEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The version, set in keys on a field that runs off the page. The last key lights up and stays lit; from it one soft
 * light goes slowly round the version, and the keys it passes catch a little of it. Nothing changes place, and a round
 * ends exactly where the next begins. The cover of every update.
 */
class CoverKeys(context: Context, private val version: String) : Hero(context) {
    private var t0 = 0L; private var still = false
    private var lights: Lamps? = null; private val move = Matrix(); private val g = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = SettingsStyle.medium; textAlign = Paint.Align.CENTER }
    override fun start(still: Boolean) { this.still = still; t0 = now; invalidate() }
    override fun onDraw(c: Canvas) { val n = version.length; val e = if (still || t0 == 0L) (if (still) LEAD + RISE else 0L) else now - t0
        val f = Design.EASE_STANDARD.getInterpolation(((e - LEAD) / RISE.toFloat()).coerceIn(0f, 1f))
        val tall = height > width; val k = (if (tall) min(width / 3.9f, height * .2f) else min(min(height * .34f, width / 6.7f), 168 * dp)).roundToInt() / 2 * 2f; val pitch = (k * 1.115f).roundToInt().toFloat(); val r = k * .19f; val hair = StageInk.line(dp, Design.STROKE_HAIRLINE)
        // off centre: the words have the left (or the foot) to themselves, and the keys run off the other sides
        val mid = (if (tall) width * .56f else width - EDGE * dp - pitch * n / 2f + (pitch - k) / 2).roundToInt().toFloat(); val cy = (if (tall) height * .27f else height * .5f).roundToInt().toFloat(); val lamp = mid + (n - 1) / 2f * pitch
        // where the light is: out of the lit key, over the top row, and back along the bottom one. It sets off gently
        val gone = (e - LEAD).coerceAtLeast(0).toFloat().let { if (it < SET_OFF) it * it / (2 * SET_OFF) else it - SET_OFF / 2f }
        val turn = if (still) 0.0 else gone % ROUND / ROUND.toDouble() * 2 * PI; val wide = (n - 1) / 2f * pitch + pitch * .35f; val lx = mid + wide * cos(turn).toFloat(); val ly = cy - pitch * .95f * sin(turn).toFloat()
        // One round light that slides over the keys, not a colour for each key: a colour changes in whole steps, and on a large dark key you see them
        val lamps = lights?.takeIf { it.reach == REACH * pitch } ?: Lamps(REACH * pitch).also { lights = it }
        move.setTranslate(lx, ly); lamps.goes.setLocalMatrix(move); move.setTranslate(lamp, cy); lamps.stays.setLocalMatrix(move)
        fun light(q: RectF, round: Float, much: Float, line: Float = 0f) { g.shader = lamps.both; g.alpha = (much * f / ROOM).roundToInt(); g.style = if (line > 0) Paint.Style.STROKE else Paint.Style.FILL; g.strokeWidth = line; c.drawRoundRect(q, round, round, g) }
        val rows = (height / pitch).toInt() + 1; val cols = (width / pitch).toInt() + 1; val from = if (tall) height * .4f else width * .4f; val clear = if (tall) height * .52f else width * .56f
        for (row in -rows..rows) for (col in -cols..cols) { if (row == 0 && abs(col) <= (n - 1) / 2) continue
            val x = mid + (col + if (row % 2 == 0) 0f else .5f) * pitch; val y = cy + row * pitch; if (x < -k || x > width + k || y < -k || y > height + k) continue
            val near = if (tall) 1 - ((y - from) / (clear - from)).coerceIn(0f, 1f) else ((x - k / 2 - from) / (clear - from)).coerceIn(0f, 1f); val a = min(near, ((height - y) / (height * .22f)).coerceIn(0f, 1f)); if (a <= 0f) continue
            val q = StageInk.snap(RectF(x - k / 2, y - k / 2, x + k / 2, y + k / 2))
            p.style = Paint.Style.FILL; p.color = Contrast.withAlpha(Design.STAGE_KEY_COLD, (Design.STAGE_FIELD_KEY * a).roundToInt()); c.drawRoundRect(q, r, r, p); light(q, r, Design.STAGE_FIELD_KEY * a * .3f)
            val hit = if (presses && !still) pressed(row, col, gone % ROUND) * a else 0f; if (hit > 0) { p.color = Contrast.withAlpha(SettingsStyle.accent, (PRESS_FACE * hit).roundToInt()); c.drawRoundRect(q, r, r, p) }
            q.inset(hair / 2, hair / 2); p.style = Paint.Style.STROKE; p.strokeWidth = hair; p.color = Contrast.withAlpha(Color.WHITE, (Design.STAGE_FIELD_EDGE * a).roundToInt()); c.drawRoundRect(q, r - hair / 2, r - hair / 2, p); light(q, r - hair / 2, Design.STAGE_FIELD_GLOW * a * 1.15f, hair); if (hit > 0) { p.color = Contrast.withAlpha(SettingsStyle.accent, (PRESS_EDGE * hit).roundToInt()); c.drawRoundRect(q, r - hair / 2, r - hair / 2, p) } }
        version.forEachIndexed { i, ch -> val last = i == n - 1; val x = mid + (i - (n - 1) / 2f) * pitch; val lit = if (last) f else 0f; val lip = StageInk.line(dp, LIP); val top = cy - k / 2
            val face = mix(Design.STAGE_TILE_KEY, SettingsStyle.accent, lit); p.style = Paint.Style.FILL
            p.color = mix(face, Color.BLACK, .42f); c.drawRoundRect(x - k / 2, top, x + k / 2, top + k, r, r, p); p.color = face; c.drawRoundRect(x - k / 2, top, x + k / 2, top + k - lip, r, r, p); if (!last) light(RectF(x - k / 2, top, x + k / 2, top + k - lip), r, 255 * .12f)
            t.textSize = k * .56f; t.color = mix(Design.SHOWCASE_KEY_INK, Design.INK_DARK, ((lit - .15f) / .6f).coerceIn(0f, 1f)); val base = top + (k - lip) / 2 + t.textSize * .335f
            if (ch == '.') c.drawCircle(x, base - t.textSize * .075f, t.textSize * .082f, t) else c.drawText("$ch", x, base, t) }
        if (!still) again() }
    /**
     * Both lights as one, each with its grain in the same stroke ([Backdrop.grain]): laid on so thinly they are only a few shades strong,
     * and without it you see the edge of every shade. Laid on that thinly, about three shades of the grain are left.
     */
    private class Lamps(val reach: Float) { private fun lamp(most: Float) = RadialGradient(0f, 0f, reach, IntArray(STOPS + 1) { i -> val v = 1 - i / STOPS.toFloat(); Contrast.withAlpha(SettingsStyle.accent, (255 * most * v * v * (3 - 2 * v)).roundToInt()) }, null, Shader.TileMode.CLAMP)
        val goes = lamp(ROOM); val stays = lamp(LAMP * ROOM); val both = ComposeShader(ComposeShader(goes, stays, PorterDuff.Mode.ADD), Backdrop.grain(18), PorterDuff.Mode.ADD) }
    /** How lit this key is by a quiet press: quickly there, slowly gone, always at the same moments of a round, so the round still ends where it began. */
    private fun pressed(row: Int, col: Int, at: Float): Float { val since = PRESSES.firstOrNull { it[1] == row && it[2] == col }?.let { at - it[0] } ?: return 0f; return if (since < 0) 0f else if (since < 90) since / 90 else (1 - (since - 90) / 750).coerceAtLeast(0f).let { it * it } }
    companion object { /** Keys pressed now and then on the cover (Emre's pick of 26 Dec 2026, U36-1B). False = the light alone (1A). */ internal var presses = true
        /** When in the round, which row, which key: on the side the light isn't. */ private val PRESSES = listOf(intArrayOf(1000, 1, 0), intArrayOf(1420, 1, -1), intArrayOf(3300, 1, 1), intArrayOf(5300, -1, -1), intArrayOf(5680, -1, 0)); private const val PRESS_FACE = 46; private const val PRESS_EDGE = 110
        const val LEAD = 350L; const val RISE = 1100L; /** Once round the version: slow enough to notice only when you look. */ const val ROUND = 8000L; private const val LIP = 5f; private const val EDGE = 40f; private const val REACH = 2.3f; private const val SET_OFF = 1200f; private const val STOPS = 12; /** What stays on round the lit key. */ private const val LAMP = .3f; /** How strong the light is in its picture, so both of them and the grain fit in it together: past full, blue turns green. */ private const val ROOM = .7f }
}

/** The keyboard itself, at the size you type on it. */
open class BoardHero(context: Context, protected var s: KeyboardSettings) : Hero(context) {
    val kb = board()
    protected fun board() = KeyGridView(context).apply { followsRemap = true; clearsBehind = false; pivotX = 0f; pivotY = 0f }
    private val full = resources.configuration.screenWidthDp.toFloat()
    init { kb.listener = object : KeyGridView.Listener { override fun onText(text: String) = typed(text); override fun onDelete() = typed(null); override fun onEnter() = entered(); override fun onTool(tool: Tool) = used(tool); override fun onClip(index: Int) {}; override fun onWord(word: String) = took(word); override fun onReplaceLast(expected: String, replacement: String) = swapped(expected, replacement) }
        dress(s); kb.setField(FieldKind.TEXT); addView(kb) }
    /** What the keyboard sends: letters (null: delete), Enter, a tool, a suggested word, and an accent for the letter before it. */
    open fun typed(text: String?) {}
    open fun entered() {}
    open fun used(tool: Tool) {}
    open fun took(word: String) {}
    open fun swapped(expected: String, replacement: String) = true
    fun dress(s: KeyboardSettings) { this.s = s; kb.wears(s) }
    protected fun KeyGridView.wears(s: KeyboardSettings) = applySettings(s.forControls(Controls.of(context, s)))
    private fun size(wider: Float = 1f) { fun lay(px: Int) = kb.measure(MeasureSpec.makeMeasureSpec(px, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        // (halves need their room where the screen has it: a page drawn bigger makes it look narrower than it is)
        lay(max((full * wider * dp).roundToInt(), if (s.split && SplitRoom.splitPossible((context as? StageActivity)?.real ?: context, s.language)) kotlin.math.ceil(SplitRoom.need(Layouts.splitHalfUnits(s.language)) * dp).toInt() else 0))
        // the PC's keyboard has the PC's shape, whatever this screen makes of its own
        if (inPanel) lay((kb.measuredHeight * PC_SHAPE).roundToInt()) }
    override fun wants(w: Float): Float { size(); return if (inPanel) w / PC_SHAPE else kb.measuredHeight / dp * (w + 2 * out) / full }
    override fun onMeasure(w: Int, h: Int) { size(); setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
        // Where the room is lower than the keyboard would be, its keys get wider, so it still fills the page from margin to margin
        val more = kb.measuredHeight.toFloat() * (measuredWidth + 2 * out * dp) / (kb.measuredWidth.toFloat() * measuredHeight.coerceAtLeast(1)); if (more > 1.01f && !inPanel) size(min(more, 1.35f)) }
    protected var k = 1f
    /** Two halves stand a little inside the keyboard's own width: that much wider, and their edges meet the page's margin. */
    private val out get() = if (edged) 0f else HALVES_IN
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { k = min((width + 2 * out * dp) / kb.measuredWidth, height / kb.measuredHeight.toFloat()); kb.scaleX = k; kb.scaleY = k; val x = ((width - kb.measuredWidth * k) / 2).roundToInt(); val y = (height - kb.measuredHeight * k).roundToInt(); kb.layout(x, y, x + kb.measuredWidth, y + kb.measuredHeight) }
    private val round = Path()
    override fun drawChild(c: Canvas, v: View, t: Long): Boolean { if (inPanel) return keys(c, v, t); return framed(c, RectF(v.left.toFloat(), v.top.toFloat(), v.left + v.width * k, v.top + v.height * k), v.alpha) { keys(c, v, t) } }
    protected fun keys(c: Canvas, v: View, t: Long) = super.drawChild(c, v, t)
    /** Round corners and one edge round whatever [draw] puts in [b]. */
    protected fun framed(c: Canvas, b: RectF, alpha: Float, draw: () -> Boolean): Boolean { val r = 14 * dp; round.reset(); round.addRoundRect(b, r, r, Path.Direction.CW); val s0 = c.save(); c.clipPath(round); val m = draw(); c.restoreToCount(s0)
        if (edged && alpha > 0f) { p.style = Paint.Style.STROKE; p.strokeWidth = dp; p.color = mix(edgeWas, edge, page.ground.part).let { e -> if (alpha < 1f) Contrast.withAlpha(e, (android.graphics.Color.alpha(e) * alpha).roundToInt()) else e }; b.inset(dp / 2, dp / 2); c.drawRoundRect(b, r, r, p) }; return m }
    /** It stands in a panel someone else draws (the PC's keyboard window): no corners or edge of its own. */
    var inPanel = false
    var edged = true; protected set
    private var edgeWas = Design.TRACK; protected var edge = Design.TRACK; set(v) { edgeWas = field; field = v }
    /** Another keyboard in its place: there in the first frame, and up to full light in a moment. */
    protected fun relight() { turned = now; invalidate() }
    private var turned = 0L
    override fun dispatchDraw(c: Canvas) { val f = if (turned == 0L) 1f else ((now - turned) / Design.MOTION_STAGE.toFloat()).coerceIn(0f, 1f); if (f >= 1f) return super.dispatchDraw(c)
        val s = c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * (Design.STAGE_FIRST + (1 - Design.STAGE_FIRST) * f)).roundToInt()); super.dispatchDraw(c); c.restoreToCount(s); again() }
    fun toLetter(l: String) { for (i in 0 until 60) if (kb.stepTowards(l) != false) return }
    /** Two sticks: which half has this letter. */
    protected fun onRight(l: String): Boolean { kb.steer(true, 0, 0); return kb.stepsTo(l) < 60 }
    private companion object { const val HALVES_IN = 6.7f; const val PC_SHAPE = 4.3f }
    /** The middle of the highlighted key, on the page. */
    internal fun at() = spot()
    protected fun spot(): PointF { val r = kb.focusTargetForCheck(); return PointF(left + kb.left + r.centerX() * k, top + kb.top + r.centerY() * k) }
}

/** Three ways to type: the real switch, on the real keyboard. It shows itself until you press it. */
class WaysHero(context: Context, s: KeyboardSettings, private val ways: List<WayToType>, first: WayToType = WayToType.NORMAL, val teaches: Boolean = true) : BoardHero(context, first.on(s)), Asks {
    var way = first; private set
    override val first get() = ways.indexOf(way).coerceAtLeast(0)
    private var cue: StageCue? = null; private var mine = false; private var held = false
    override fun asks(g: StageGrid, style: ButtonStyle): View = StageCue(context, listOf(ControllerButton.R2, ControllerButton.L3), style, if (g.low) 1.9f else 2.3f).also { cue = it }
    fun use(w: WayToType) { val new = w != way; way = w; edged = w == WayToType.NORMAL; dress(w.on(s).copy(showHints = false)); page.names?.show(ways.indexOf(w)); requestLayout(); if (new) relight() else invalidate() }
    fun step(d: Int): Boolean { val i = ways.indexOf(way) + d; if (i !in ways.indices) return false; use(ways[i]); return true }
    private fun round() = use(ways[(ways.indexOf(way) + 1) % ways.size])
    override fun start(still: Boolean) { toLetter("g"); use(way); if (still || !teaches) return
        loop(1300L to { cue?.down = setOf(ControllerButton.R2) }, 260L to { cue?.down = setOf(ControllerButton.R2, ControllerButton.L3); round() }, 220L to { cue?.down = emptySet() }, 380L to { live(0) }, 260L to { live(1) }, 260L to { live(2) }, 260L to { live(3) }) }
    override fun pick(i: Int): Boolean { mine = true; stop(); cue?.down = emptySet(); if (ways[i] == way) return false; use(ways[i]); return true }
    /** A few steps, so you see how it's steered: one highlight, or one for each stick. */
    private fun live(i: Int) { if (way == WayToType.TWO_STICKS) kb.steer(i % 2 == 0, if (i < 2) 1 else -1, 0) else kb.moveFocus(listOf(1, 0, -1, 0)[i], listOf(0, 1, 0, -1)[i]) }
    override fun sound(code: Int) = if (code == KeyEvent.KEYCODE_BUTTON_THUMBL && held) Sound.MOVE else Sound.NONE          // RT is only held
    override fun button(code: Int, down: Boolean): Boolean { if (!teaches) return false
        val b = when (code) { KeyEvent.KEYCODE_BUTTON_R2 -> ControllerButton.R2; KeyEvent.KEYCODE_BUTTON_THUMBL -> ControllerButton.L3; else -> return false }
        if (!mine) { mine = true; stop(); cue?.down = emptySet() }
        cue?.let { it.down = if (down) it.down + b else it.down - b }
        if (b == ControllerButton.R2) held = down else if (down && held) round(); return true }
}

/** A large word as it's typed: bright up to the cursor, the letters still to come faint. The welcome's first word, wherever a word matters. */
class Lettering(private val dp: Float) {
    val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = SettingsStyle.medium; letterSpacing = .03f }
    fun width(s: String, size: Float): Float { t.textSize = size; return t.measureText(s) }
    /** [typed] letters are there, the last one [fresh] (1: just now). The cursor stands after it, unless [cursor] says no. */
    fun draw(c: Canvas, s: String, x0: Float, base: Float, size: Float, typed: Int, fresh: Float = 0f, cursor: Boolean = true, faint: Boolean = true) { t.textSize = size; var x = x0; val gap = size * .07f
        fun bar(at: Float) { t.color = SettingsStyle.accent; c.drawRect(at, base - size * .82f, at + maxOf(2 * dp, size * .027f), base + size * .17f, t) }
        s.forEachIndexed { i, ch -> if (i == typed && cursor) bar(x - gap * if (i == 0) 1.5f else .35f)
            t.color = if (i < typed - 1) Design.TEXT_PRIMARY else if (i == typed - 1) mix(Design.TEXT_PRIMARY, SettingsStyle.accent, fresh) else Contrast.withAlpha(Color.WHITE, if (faint) Design.STAGE_WORD_OFF else 0)
            c.drawText("$ch", x, base, t); x += t.measureText("$ch") }
        if (typed >= s.length && cursor) bar(x + gap * .5f) }
}

/**
 * Two sticks at work: each stick has its own highlight, and while one types the other is already on its way.
 * It writes by itself until you take over with your own sticks.
 */
class SticksHero(context: Context, s: KeyboardSettings, private val words: String) : BoardHero(context, WayToType.TWO_STICKS.on(s).copy(wordSuggestions = false)) {
    override val hands = DevicePictureView(context)
    private val line = TypeLine(context); override val typing get() = line
    private val sides = JobMap.halfButtons(s.twoStickPreset).map { DevicePicture.keyFor(it)!! }; private val left get() = sides[0]; private val right get() = sides[1]
    private var mine = false; private var done = 0; private val push = HashMap<String, PointF>()
    init { edged = false }
    override fun typed(text: String?) { if (mine) { line.write(if (text == null) line.text.dropLast(1) else (line.text + text).takeLast(MOST)) } }
    private fun lean(stick: String, x: Float, y: Float) { push[stick] = PointF(x, y); hands.stickPush = HashMap(push) }
    override fun start(still: Boolean) { if (mine) return; line.goal = words; done = 0; line.write(""); half(false, "f"); half(true, "j"); if (still) { done = 4; line.write(words.take(4)); lean("LS", -.8f, .2f); lean("RS", .5f, -.7f); return }
        after(afterLead(700)) { go() } }
    override fun stop() { super.stop(); if (!mine) { push.clear(); hands.stickPush = emptyMap(); hands.held = emptySet() } }
    private fun half(r: Boolean, l: String) { kb.steer(r, 0, 0); for (i in 0 until 40) if (kb.stepTowards(l) != false) return }
    /** Both hands at once: one step for each stick every beat; whoever is on the next letter, and whose turn it is, types it. */
    private fun go() { if (done >= words.length) return after(2600) { start(false) }
        val next = words[done]; if (next == ' ') { hands.flash(JobHints.key("Y")); done++; line.write(words.take(done)); return after(BEAT) { go() } }
        val turn = onRight("$next"); val other = words.drop(done + 1).firstOrNull { it != ' ' && onRight("$it") != turn }
        fun step(r: Boolean, l: String): Boolean { kb.steer(r, 0, 0); val was = spot(); val there = kb.stepTowards(l) != false; val at = spot(); val s = if (r) "RS" else "LS"
            if (there) lean(s, 0f, 0f) else { val dx = at.x - was.x; val dy = at.y - was.y; val m = hypot(dx, dy).coerceAtLeast(1f); lean(s, dx / m, dy / m) }; return there }
        other?.let { step(!turn, "$it") }; val there = step(turn, "$next")
        if (!there) return after(BEAT) { go() }
        after(PRESS / 2) { hands.flash(if (turn) right else left); kb.pressHalf(turn); after(PRESS) { kb.releaseHalf(turn); done++; line.write(words.take(done)); after(BEAT) { go() } } } }

    // ---- Your own sticks ------------------------------------------------------------------------------------------
    private val feel = SticksFeel(this) { r, dx, dy -> take(); kb.steer(r, dx, dy); (context as? StageActivity)?.moved() }
    private fun take() { if (mine) return; stop(); mine = true; line.goal = ""; line.write("") }
    override fun sticks(e: android.view.MotionEvent): Boolean { val took = feel.read(e); if (mine) { lean("LS", feel.x[0], feel.y[0]); lean("RS", feel.x[1], feel.y[1]) }; return took }
    override fun sound(code: Int) = Sound.KEY
    override fun button(code: Int, down: Boolean): Boolean { val key = DevicePicture.keyFor(code)
        if (key == left || key == right) { if (down) { take(); hands.flash(key); kb.pressHalf(key == right) } else if (mine) kb.releaseHalf(key == right); return true }
        if (!mine || !down) return false
        when (DevicePicture.keyFor(JobHints.map.role(code))) { "X" -> typed(null); "Y" -> typed(" "); else -> return false }; hands.flash(key!!); return true }
    private companion object { const val BEAT = 105L; const val PRESS = 90L; const val MOST = 16 }
}

/** Two sticks turned into steps, one stick for each half: a step at once, then on while it stays pushed. */
class SticksFeel(private val by: View, private val step: (right: Boolean, dx: Int, dy: Int) -> Unit) {
    val x = FloatArray(2); val y = FloatArray(2); private val dir = arrayOf(0 to 0, 0 to 0)
    private val again = Array(2) { i -> object : Runnable { override fun run() { val (a, b) = dir[i]; if (a == 0 && b == 0) return; step(i == 1, a, b); by.postDelayed(this, NEXT) } } }
    fun read(e: android.view.MotionEvent): Boolean { val lx = e.getAxisValue(android.view.MotionEvent.AXIS_X); val ly = e.getAxisValue(android.view.MotionEvent.AXIS_Y); val rx = e.getAxisValue(android.view.MotionEvent.AXIS_Z); val ry = e.getAxisValue(android.view.MotionEvent.AXIS_RZ)
        val was = dir.any { it != 0 to 0 }; put(0, lx, ly); put(1, rx, ry); return was || dir.any { it != 0 to 0 } }
    private fun put(i: Int, a: Float, b: Float) { x[i] = a; y[i] = b; val far = maxOf(abs(a), abs(b)); val on = far > if (dir[i] == 0 to 0) .55f else .4f
        val d = if (!on) 0 to 0 else if (abs(a) >= abs(b)) (if (a > 0) 1 else -1) to 0 else 0 to (if (b > 0) 1 else -1)
        if (d == dir[i]) return; dir[i] = d; by.removeCallbacks(again[i]); if (on) { step(i == 1, d.first, d.second); by.postDelayed(again[i], FIRST) } }
    private companion object { const val FIRST = 260L; const val NEXT = 95L }
}

/**
 * What is being typed, large, as on the welcome's first word: bright up to the cursor, what's still missing faint, and
 * what comes after it bright again. Always beside what you hold, never inside its screen.
 */
class TypeLine(context: Context) : View(context) { private val dp = resources.displayMetrics.density; private val t = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = SettingsStyle.medium; letterSpacing = .05f; fontFeatureSettings = "'kern' 0" }          // every letter keeps its own place, whatever stands beside it
    var text = ""; private set; private var picked = ""; private var tail = ""; private var since = 0L; private var opens = false
    /** The whole line as it should become; the missing part shows faintly. */
    var goal = ""; set(v) { field = v; fresh = true; invalidate() }
    private var fresh = false          // a new line stands there: nobody typed it just now
    fun write(before: String, picked: String = "", after: String = "") { if (fresh) { fresh = false; since = 0L; opens = false } else if (before.length > text.length) { since = android.os.SystemClock.uptimeMillis(); opens = before.endsWith(" ") && after.isNotEmpty() }; text = before; this.picked = picked; tail = after; contentDescription = before + picked + after; invalidate() }
    private val ghost get() = if (picked.isEmpty() && goal.length > text.length + tail.length && goal.startsWith(text) && goal.endsWith(tail)) goal.substring(text.length, goal.length - tail.length).takeUnless { it.isBlank() && tail.isNotEmpty() }.orEmpty() else ""          // a space still to come can't be seen: the words stand together until you put it there
    override fun onDraw(c: Canvas) { var size = min(height * .8f, 74 * dp); t.textSize = size; val all = text + ghost + picked + tail; val longest = maxOf(t.measureText(all), t.measureText(goal)) + size * .1f + 14 * dp; if (longest > width) { size *= width / longest; t.textSize = size }
        val base = height / 2f + size * .34f; var x = 4 * dp; val age = android.os.SystemClock.uptimeMillis() - since; val f = 1 - (age / 260f).coerceIn(0f, 1f); val bar = maxOf(2 * dp, size * .034f)
        // the space you put in pushes the next word along: a good part of the way at once, the rest in a moment
        // inside a word that stands there already, the cursor gets a little air on both sides
        val air = if (tail.isNotEmpty() && picked.isEmpty()) size * .1f else 0f
        val push = if (opens) (1 - (age / 160f).coerceIn(0f, 1f)).let { it * it * .6f } * t.measureText(" ") else 0f
        fun put(s: String, colour: Int) { t.color = colour; c.drawText(s, x, base, t); x += t.measureText(s) }
        if (text.isNotEmpty()) { put(text.dropLast(1), Design.TEXT_PRIMARY); put(text.takeLast(1), mix(Design.TEXT_PRIMARY, SettingsStyle.accent, f)) }
        if (picked.isEmpty()) { t.color = SettingsStyle.accent; // between two letters, in the middle of the room they have anyway: no letter moves when it passes
            val at = x + (if (air > 0f) (air - bar) / 2 else if (text.isEmpty()) -bar * .5f - size * .03f else if (ghost.isEmpty() && tail.isEmpty()) size * .03f else -bar / 2) - if (text.endsWith(" ")) push else 0f; c.drawRect(at, base - size * .82f, at + bar, base + size * .17f, t); x += air }
        else { val w = t.measureText(picked); t.color = Contrast.withAlpha(SettingsStyle.accent, Design.STAGE_CUE_LIT); c.drawRoundRect(x - 2 * dp, base - size * .84f, x + w + 2 * dp, base + size * .2f, 5 * dp, 5 * dp, t); put(picked, Design.TEXT_PRIMARY) }
        put(ghost, Contrast.withAlpha(Color.WHITE, Design.STAGE_WORD_OFF)); x -= push; put(tail, Design.TEXT_PRIMARY); if (f > 0) postInvalidateOnAnimation() }
}

/** The six jobs people know best. */
private val HOME = listOf(Job.TYPE, Job.DELETE, Job.SPACE, Job.SHIFT, Job.SYMBOLS, Job.ENTER)

/**
 * Button mapping, as a game's controls screen: what it does on the left, the button for it on the right. One job after
 * another asks for a button; the button lights on what you hold, and stands in for the old one, which stays beside it,
 * greyed, so you see what changed. The six jobs you use most are here; press the button of another and it joins them.
 */
class JobHero(context: Context, s: KeyboardSettings, private val style: ButtonStyle) : Hero(context) {
    override val hands = DevicePictureView(context)
    private val missing = ButtonRoles.missing(JobHints.controller); private val sticks = Controls.of(context, s).sticks
    private val own = Job.MAPPABLE.mapNotNull { j -> JobHints.map.buttonFor(j)?.takeIf { it !in missing && (sticks || it !in STICK_CLICKS) }?.let { j to ButtonRemap.BUTTON_OF[it]!! } }
    private val jobs = own.map { it.first }; private val has = own.map { it.second }.toTypedArray()
    /** Which of them are on the page. */
    private val rows = HOME.map { jobs.indexOf(it) }.filter { it >= 0 }.toIntArray()
    private val lit = LongArray(own.size); private var asking = -1; private var askedAt = 0L; private var mine = false
    private val pen = BadgePainter(resources.displayMetrics.density).apply { style = this@JobHero.style }; private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = SettingsStyle.medium }; private val arrow = Paint(Paint.ANTI_ALIAS_FLAG)
    internal fun mapForCheck() = jobs.zip(has.toList()).toMap()
    internal fun shownForCheck() = rows.map { jobs[it] }
    internal fun litForCheck() = rows.count { it == asking || lit[it] != 0L && now - lit[it] < 1600 }
    /** One highlight, as in Settings: it leaves the row before the moment another one has it. */
    private fun light(i: Int) { lit.fill(0); if (i >= 0) lit[i] = now }
    private fun ask(j: Job) { light(-1); asking = jobs.indexOf(j); askedAt = now; invalidate() }
    private fun give(b: ControllerButton) { val i = asking; if (i < 0) return; val from = has.indexOf(b); val old = has[i]; hands.flash(DevicePicture.keyFor(b), 900); has[i] = b; if (from >= 0) has[from] = old; light(i); asking = -1; invalidate() }
    private fun back() { asking = -1; own.forEachIndexed { i, r -> has[i] = r.second; lit[i] = 0 }; invalidate() }
    override fun start(still: Boolean) { if (mine) return; if (still) { ask(Job.DELETE); give(ControllerButton.L1); return }
        val turns = listOf(Job.DELETE to ControllerButton.L1, Job.SPACE to ControllerButton.R1, Job.ENTER to ControllerButton.L3.takeIf { it in has }).filter { it.first in jobs && it.second != null && it.second in has }
        val acts = ArrayList<Pair<Long, () -> Unit>>(); turns.forEachIndexed { n, (j, b) -> acts += (if (n == 0) 1100L else 1500L) to { ask(j) }; acts += 1000L to { give(b!!) } }; acts += 3200L to { back() }; loop(*acts.toTypedArray()) }
    /** Press any button that isn't on the bar: the job it does for you lights up. */
    override fun button(code: Int, down: Boolean): Boolean { val b = ButtonRemap.KEYS.entries.firstOrNull { it.value == code }?.key ?: return false; if (b == ControllerButton.A || b == ControllerButton.B || b == ControllerButton.Y) return false
        if (!down) return true; if (!mine) { mine = true; stop(); back() }
        hands.flash(DevicePicture.keyFor(b)); val i = has.indexOf(b); if (i >= 0) { if (i !in rows) rows[rows.lastIndex] = i; light(i) }; invalidate(); return true }
    override fun onDraw(c: Canvas) { val n = rows.size; val far = if (width > 420 * dp) 1.15f else 1f; val g = (min(9 * dp, height * .022f)).roundToInt().toFloat(); val rh = min((height - g * (n - 1)) / n, 62 * far * dp).roundToInt().toFloat(); val top = ((height - rh * n - g * (n - 1)) / 2).roundToInt().toFloat(); val r = min(14 * dp, rh * .26f); val hair = StageInk.line(dp, Design.STROKE_HAIRLINE); val ring = StageInk.line(dp, Design.STROKE_FOCUS)
        pen.scale = 1f; pen.scale = rh * .52f / pen.height; val pad = min(rh * .42f, width * .055f); val slot = has.maxOf { pen.width(it, real = true) }; val gap = rh * .3f; val arm = rh * .34f
        var size = min(rh * .36f, 19 * far * dp); t.textSize = size; val room = width - 2 * pad - 2 * slot - arm - 2.4f * gap; val most = HOME.maxOf { t.measureText(it.label) }; if (most > room) size *= room / most
        var moving = asking >= 0; val end = width - pad
        rows.forEachIndexed { at, i -> val y = top + at * (rh + g); val q = RectF(0f, y, width.toFloat(), y + rh); val cy = y + rh / 2; val age = if (lit[i] == 0L) 9999L else now - lit[i]; val glow = 1 - ((age - 1100) / 500f).coerceIn(0f, 1f); val on = i == asking; if (age < 1600) moving = true
            val f = if (on) 1f else glow; StageInk.card(c, p, q, r, mix(Design.STAGE_TILE, Design.STAGE_TILE_ON, f), mix(Design.STAGE_TILE_EDGE, SettingsStyle.accent, f), if (on) ring else hair)
            // a longer name (you pressed its button) makes itself fit, the others stay as they are
            t.textSize = size; t.measureText(jobs[i].label).let { if (it > room) t.textSize = size * room / it }; t.color = Design.TEXT_PRIMARY; t.textAlign = Paint.Align.LEFT; c.drawText(jobs[i].label, pad, cy - (t.ascent() + t.descent()) / 2, t)
            if (on) { t.color = SettingsStyle.accent; t.textAlign = Paint.Align.RIGHT; c.drawText("Press a button", end, cy - (t.ascent() + t.descent()) / 2, t); return@forEachIndexed }
            // the button it has: in a column of its own, each in the middle of it
            val b = has[i]; val x = end - slot / 2; val was = own[i].second
            pen.draw(c, b, x - pen.width(b, real = true) / 2, cy, real = true)
            if (b != was) { val l = end - slot - gap; val half = arm / 2; StageInk.sign(c, l - half, cy, half, Design.STAGE_FRAME, arrow) { k, ax, ay, s, pt -> k.drawLine(ax - s, ay, ax + s, ay, pt); k.drawLine(ax + s * .3f, ay - s * .62f, ax + s, ay, pt); k.drawLine(ax + s * .3f, ay + s * .62f, ax + s, ay, pt) }
                val bw = pen.width(was, real = true); val ox = l - arm - gap - slot / 2 - bw / 2; val a = c.saveLayerAlpha(ox - dp, y, ox + bw + dp, y + rh, Design.STAGE_WAS); pen.draw(c, was, ox, cy, real = true); c.restoreToCount(a) } }
        if (moving) again() }
}

/** The buttons that do these jobs for you now, in a row. All of them light when they take over. */
@SuppressLint("ViewConstructor")
class JobRow(context: Context, jobs: List<Job>, style: ButtonStyle, size: Float) : View(context) {
    private val dp = resources.displayMetrics.density; private val pen = BadgePainter(dp).apply { this.style = style; scale = size }; private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val gap = 7 * dp * size
    private val buttons = jobs.mapNotNull { JobHints.button(it) }; /** How far they have taken over: they light one after the other, and go out the same way back. */ var part = 0f; set(v) { if (field != v) { field = v; invalidate() } }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((buttons.sumOf { pen.width(it, real = true).toDouble() }.toFloat() + gap * (buttons.size - 1) + 4 * dp).roundToInt(), (pen.height + 6 * dp).roundToInt())
    override fun onDraw(c: Canvas) { var x = 2 * dp; val y = height / 2f; buttons.forEachIndexed { i, b -> val w = pen.width(b, real = true); pen.draw(c, b, x, y, real = true); val f = (part * (1 + .15f * (buttons.size - 1)) - .15f * i).coerceIn(0f, 1f)
            if (f > 0) { val q = RectF(x, y - pen.height / 2, x + w, y + pen.height / 2); p.style = Paint.Style.STROKE; p.strokeWidth = Design.STROKE_FOCUS * dp; p.color = Contrast.withAlpha(SettingsStyle.accent, (255 * f).roundToInt()); c.drawRoundRect(q, q.height() / 2, q.height() / 2, p) }; x += w + gap } }
}

/** Fewer keys: the keys whose job a button already does leave, and come back. */
class FewerHero(context: Context, s: KeyboardSettings) : BoardHero(context, s.copy(leanKeys = false, split = false, twoStick = false)), Asks {
    private var row: JobRow? = null; internal var few = false; private set
    /**
     * The same keyboard with fewer keys. The keys that stay have the same places on both, so with their tops together one turns into the
     * other: the keys move down as one, the last row goes out under the edge, and only what changes dissolves. Neither is laid out or
     * drawn again on the way, and the frame round them is one.
     */
    internal val lean = board().apply { keepProportions = true; wears(this@FewerHero.s.copy(leanKeys = true)); setField(FieldKind.TEXT); this@FewerHero.addView(this) }
    /** Where it is, 0 every key to 1 fewer keys. A press only changes where it is going: on from here, quick at first, never past the end. */
    internal var part = 0f; private set
    private var from = 0f; private var push = 0f; private var t0 = 0L; private var still = false
    private val end get() = if (few) 1f else 0f
    private val rate = Design.MOTION_FOLD
    private fun move() { val t = (now - t0) / 1000f; val a = from - end; val e = kotlin.math.exp(-rate * t); part = if (still) end else (end + (a + (push + rate * a) * t) * e).let { if (kotlin.math.abs(it - end) < NEAR) end else it.coerceIn(0f, 1f) }
        row?.part = part; page.names?.slide(part); invalidate(); if (part != end) postOnAnimation(step) }
    private val step = Runnable { move() }
    /** How fast it is going now, in whole ways per second. */
    private fun speed(): Float { val t = (now - t0) / 1000f; val a = from - end; val b = push + rate * a; return if (part == end) 0f else (b - rate * (a + b * t)) * kotlin.math.exp(-rate * t) }
    override fun asks(g: StageGrid, style: ButtonStyle): View = JobRow(context, listOf(Job.SHIFT, Job.DELETE, Job.SYMBOLS, Job.SPACE, Job.ENTER), style, if (g.low) 1.35f else 1.7f).also { row = it }
    fun use(on: Boolean) { if (on == few) return; val going = speed(); few = on; from = part; val far = end - from; val way = if (on) 1f else -1f
        push = way * (going * way).coerceIn(rate * .5f * kotlin.math.abs(far), rate * kotlin.math.abs(far)); t0 = now - FIRST; removeCallbacks(step); move() }
    override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, h); lean.previewFit = kb.fit; lean.measure(MeasureSpec.makeMeasureSpec(kb.measuredWidth, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED) }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(ch, l, t, r, b); lean.scaleX = k; lean.scaleY = k; lean.layout(kb.left, kb.top, kb.left + lean.measuredWidth, kb.top + lean.measuredHeight) }
    private val over = Paint()
    override fun drawChild(c: Canvas, v: View, t: Long): Boolean { if (v === lean) return false; if (part == 0f) return super.drawChild(c, v, t)
        val less = ((kb.height - lean.height) * k).roundToInt(); val low = less * part; val x = kb.left.toFloat(); val y = kb.top.toFloat(); val w = kb.width * k; val h = kb.height * k
        return framed(c, RectF(x, y + low, x + w, y + h + (less + lean.height * k - h) * part), 1f) { c.translate(0f, low); if (part == 1f) return@framed keys(c, lean, t)
            // see-through keys: laid on top of each other they would be darker on the way, so each gives exactly its share (over black, as they stand on these pages)
            val shared = s.tone.clear; val a = (255 * part).roundToInt(); if (shared) c.drawColor(Color.BLACK); val all = if (shared) c.saveLayer(x, y, x + w, y + h, null) else c.save()
            if (shared) { over.alpha = 255 - a; val n = c.saveLayer(x, y, x + w, y + h, over); keys(c, kb, t); c.restoreToCount(n) } else keys(c, kb, t)
            over.alpha = a; over.xfermode = if (shared) android.graphics.PorterDuffXfermode(PorterDuff.Mode.ADD) else null; val n = c.saveLayer(x, y, x + w, y + h, over); val m = keys(c, lean, t); c.restoreToCount(n); over.xfermode = null; c.restoreToCount(all); m } }
    override fun start(still: Boolean) { this.still = still; toLetter("g"); for (i in 0 until 60) if (lean.stepTowards("g") != false) break; if (still) return use(true); loop(1500L to { use(true) }, 3200L to { use(false) }, 700L to {}) }
    override fun button(code: Int, down: Boolean): Boolean { if (code != KeyEvent.KEYCODE_BUTTON_L1 && code != KeyEvent.KEYCODE_BUTTON_R1) return false; if (down) { stop(); use(!few) }; return true }
    override fun pick(i: Int): Boolean { stop(); if (few == (i == 1)) return false; use(i == 1); return true }
    override fun touched(x: Float, y: Float) = y >= kb.top && pick(if (few) 0 else 1)
    private companion object { /** Close enough to be there. */ const val NEAR = .002f; /** The frame after a press is already on its way (ms). */ const val FIRST = 8L }
}

/** One small thing: a sign that shows it, its name, and what you'll notice. */
class Small(val sign: NewsSign, val name: String, val more: String)

/** The rest of an update as two short lists, better and fixed. Each line has its sign on a tile, all in one column, so the list can be read by its pictures. */
class ListHero(context: Context, private val groups: List<Pair<News, List<Small>>>) : Hero(context) { override val wordy get() = true
    private val t = Paint(Paint.ANTI_ALIAS_FLAG); private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun wide(s: String, size: Float, medium: Boolean): Float { t.typeface = if (medium) SettingsStyle.medium else SettingsStyle.regular; t.textSize = size; return t.measureText(s) }
    override fun onDraw(c: Canvas) { val far = if (width > 850 * dp) 1.2f else 1f; val items = groups.flatMap { it.second }; val most = groups.maxOf { it.second.size }
        // Each group its own column; on an upright screen with the height for it, one under the other
        val stacked = height > width * 1.1f && height / (items.size + HEAD * groups.size + APART) > 46 * dp; val cols = if (stacked) 1 else 2; val gap = min(width * .05f, 48 * dp); val cw = (width - gap * (cols - 1)) / cols
        val rows = if (stacked) items.size + HEAD * groups.size + APART else most + HEAD; val row = min(height / rows, 66 * far * dp); val side = min(row * .74f, min(44 * far * dp, cw * .2f)); val left = side + min(16 * dp, side * .36f)
        var name = min(18.5f * far * dp, row * .36f); val fits = items.maxOf { maxOf(wide(it.name, name, true), wide(it.more, name * MORE, false)) }; if (fits > cw - left) name *= (cw - left) / fits; val more = name * MORE
        var y = (height - row * rows) * .5f
        groups.forEachIndexed { g, (k, list) -> val x = if (stacked) 0f else g * (cw + gap)
            t.typeface = SettingsStyle.medium; t.textSize = min(15 * far * dp, name); t.color = k.colour; p.style = Paint.Style.FILL; p.color = k.colour; val hy = y + row * HEAD * .36f; c.drawCircle(x + 4 * dp, hy, 4 * dp, p); c.drawText(k.word, x + 15 * dp, hy - (t.ascent() + t.descent()) / 2, t)
            list.forEachIndexed { i, it -> val cy = y + row * (HEAD + i + .5f); StageInk.tile(c, x + side / 2, cy, side, dp, Design.STAGE_SIGN_INK, solid, it.sign::draw)
                t.typeface = SettingsStyle.medium; t.textSize = name; t.color = Design.TEXT_PRIMARY; c.drawText(it.name, x + left, cy - name * .2f, t); t.typeface = SettingsStyle.regular; t.textSize = more; t.color = Design.LIGHT_TEXT_SECONDARY; c.drawText(it.more, x + left, cy + more * 1.1f, t) }
            if (stacked) y += row * (HEAD + list.size + APART) } }
    private companion object { const val HEAD = .62f; const val APART = .35f; const val MORE = .86f }
}

/** New themes: the page itself wears them. After the last, everything goes dark but a question. */
class ThemesHero(context: Context, private val own: KeyboardSettings, private val themes: List<String>, private val hidden: Int, private val found: Boolean = false) : BoardHero(context, own) {
    private var i = -1; private var mine = false; private val count get() = themes.size + 1
    private fun tone(n: String) = (0..60).first { runCatching { Palette.toneAt(it).name == n }.getOrDefault(false) }
    fun wear(n: Int) { i = n; val at = spot(); page.names?.show(n)
        if (n < themes.size) { val t = tone(themes[n]); page.say(page.page.title, page.page.line); hush = 0L; dress(own.copy(toneIndex = t)); edge = Palette.toneAt(t).edge; page.wear(Palette.toneAt(t), at.x, at.y)}
        else { if (hush == 0L) hush = now; edge = edge; page.wear(DARK, at.x, at.y); val n3 = listOf("one", "two", "three", "four")[hidden - 1]; if (found) page.say("And the $n3 you found", THANKS) else page.say("And $n3 more", HINT) }; invalidate() }
    private var hush = 0L
    /** The keyboard you were looking at goes out as it is, and altogether, before the first dark key comes up. */
    override fun drawChild(c: Canvas, v: View, t: Long): Boolean { if (hush == 0L) return super.drawChild(c, v, t); val f = eased(hush, GONE); again(); if (f >= 1f) return false; val s = c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * (1 - f)).roundToInt()); val m = super.drawChild(c, v, t); c.restoreToCount(s); return m }
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = SettingsStyle.medium; textAlign = Paint.Align.CENTER }
    /** The ones you have to find: a dark key each, and a question that goes from one to the next. */
    override fun dispatchDraw(c: Canvas) { super.dispatchDraw(c); if (hush == 0L) return; val f = eased(hush + GONE, 320); if (f <= 0f) return again()
        val top = kb.top.toFloat(); val k0 = min((height - top) * .44f, 76 * dp); val pitch = k0 * 1.3f; val cy = top + (height - top) / 2; val r = k0 * .2f; val turn = (now - hush - GONE) / 900f
        for (i in 0 until hidden) { val x = width / 2f + (i - (hidden - 1) / 2f) * pitch; val far = (turn - i).mod(hidden + .6f); val l = if (found) (if (motion) eased(hush + GONE + 200 + i * 220L, 420) else 1f) else if (motion && turn > 0) min(far / .3f, (1.4f - far) / 1.1f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) } else 0f; val q = RectF(x - k0 / 2, cy - k0 / 2, x + k0 / 2, cy + k0 / 2)
            p.style = Paint.Style.FILL; p.color = Contrast.withAlpha(mix(Design.STAGE_TILE, SettingsStyle.accent, l * .22f), (255 * f).roundToInt()); c.drawRoundRect(q, r, r, p); q.inset(dp / 2, dp / 2); p.style = Paint.Style.STROKE; p.strokeWidth = Design.STROKE_HAIRLINE * dp; p.color = Contrast.withAlpha(mix(Design.TRACK, SettingsStyle.accent, l), (255 * f).roundToInt()); c.drawRoundRect(q, r, r, p)
            mark.textSize = k0 * .5f; mark.color = Contrast.withAlpha(mix(Design.TEXT_SECONDARY, SettingsStyle.accent, l), (255 * f).roundToInt()); if (!found) c.drawText("?", x, cy + mark.textSize * .35f, mark) else { p.strokeWidth = Design.STROKE_FOCUS * 1.4f * dp; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.color = mark.color; val u = k0 * .13f; tick.rewind(); tick.moveTo(x - 1.25f * u, cy + .1f * u); tick.lineTo(x - .35f * u, cy + u); tick.lineTo(x + 1.35f * u, cy - .95f * u); c.drawPath(tick, p) } }
        if (f < 1 || motion && (!found || turn < 3)) again() }
    private val tick = Path(); private var motion = false
    override fun start(still: Boolean) { motion = !still; toLetter("g"); if (still) return wear(0); after(500) { wear(0) }; after(500) { run() } }
    private fun run() { after(2100) { wear(i + 1); if (i < count - 1) run() } }          // it stops on the last: that one stays with you
    override fun button(code: Int, down: Boolean): Boolean { val d = when (code) { KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_DPAD_UP -> -1; KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_DPAD_DOWN -> 1; else -> return false }; if (down) { stop(); wear((i.coerceAtLeast(0) + d + count) % count) }; return true }
    override fun pick(i: Int): Boolean { stop(); if (i == this.i) return false; wear(i); return true }
    companion object { /** How long the last keyboard takes to go. */ const val GONE = 260L
        /** Where to begin, and no more than that. */
        const val HINT = "Start where your buttons light up."
        /** For whoever found them already: thanks, and still not a name. */
        const val THANKS = "Still works, 40 years later."
        /** Each name's own little key: its ground, its edge and its light. */
        fun swatch(names: List<String>): Mark { val p = Paint(Paint.ANTI_ALIAS_FLAG); return { c, i, cx, cy, u, _ -> val t = names.getOrNull(i)?.let { n -> (0..60).firstNotNullOf { k -> runCatching { Palette.toneAt(k) }.getOrNull()?.takeIf { it.name == n } } } ?: DARK; val q = RectF(cx - 12 * u, cy - 8 * u, cx + 12 * u, cy + 8 * u)
            p.style = Paint.Style.FILL; p.color = t.background; c.drawRoundRect(q, 5 * u, 5 * u, p); q.inset(.75f * u, .75f * u); p.style = Paint.Style.STROKE; p.strokeWidth = Design.STROKE_STAGE_SWATCH * u; p.color = if (t === DARK) Design.STAGE_FRAME else t.ownHighlight ?: t.edge; c.drawRoundRect(q, 4.3f * u, 4.3f * u, p)
            if (t !== DARK) { p.style = Paint.Style.FILL; c.drawRoundRect(cx - 5 * u, cy - 1.6f * u, cx + 5 * u, cy + 1.6f * u, 1.6f * u, 1.6f * u, p) } } }
        val DARK = Tone("", Design.STAGE_DARK, Color.BLACK, Color.BLACK) }
}

/** The four buttons, as printed. One of them is lit: that is the one to press. */
class FacesHero(context: Context, style: ButtonStyle, lit: Set<Int> = setOf(FaceSetup.BOTTOM), private val quiet: Boolean = false) : Hero(context) {
    var style = style; private set; private var since = 0L
    var lit = lit; set(v) { field = v; invalidate() }
    private var hit = -1; private var hitAt = 0L; var kept = -1; private set
    private val pen = BadgePainter(resources.displayMetrics.density).apply { positions = true }
    private var still = false
    override val first get() = style.ordinal
    override fun start(still: Boolean) { this.still = still; invalidate() }
    fun look(s: ButtonStyle) { if (s == style) return; style = s; since = now; invalidate() }
    /** On to the next one: it's lit, and nothing is kept. */
    fun ask(i: Int) { kept = -1; lit = setOf(i) }
    fun pressed(i: Int) { hit = i; hitAt = now; kept = i; invalidate() }
    override fun onDraw(c: Canvas) { val r = min(min(width, height) / 10.5f, 40 * dp); val k = r * SPREAD; val cx = width / 2f; val cy = height / 2f; val b = listOf(ControllerButton.X, ControllerButton.Y, ControllerButton.B, ControllerButton.A)
        val f = if (since == 0L) 1f else ((now - since) / 110f).coerceIn(0f, 1f); val breath = if (still) 1f else .62f + .38f * cos((now % 1800) / 1800.0 * 2 * PI).toFloat()
        for (i in 0..3) { val q = when (i) { 0 -> PointF(cx - k, cy); 1 -> PointF(cx, cy - k); 2 -> PointF(cx + k, cy); else -> PointF(cx, cy + k) }; val on = if (kept >= 0) i == kept else i in lit; val flash = if (i == hit) (1 - (now - hitAt) / 380f).coerceIn(0f, 1f) else 0f
            fun print(s: ButtonStyle, a: Float) { if (a <= 0) return; pen.style = s; pen.scale = 1f; pen.scale = r / (pen.width(b[i], real = true) / 2); val l = if (a < 1) c.saveLayerAlpha(q.x - r * 1.1f, q.y - r * 1.1f, q.x + r * 1.1f, q.y + r * 1.1f, (255 * a).roundToInt()) else -1; pen.draw(c, b[i], q.x - r, q.y, edged = false, real = true); if (l >= 0) c.restoreToCount(l) }
            print(style, .5f + .5f * f)
            // one solid ring, no glow: the one to press breathes a little, from your colour to nearly white
            p.style = Paint.Style.STROKE; p.strokeWidth = StageInk.line(dp, if (on) Design.STROKE_STAGE else Design.STROKE_HAIRLINE); p.color = if (on) mix(SettingsStyle.accent, Color.WHITE, if (kept >= 0) 0f else (1 - breath) * .4f) else Design.TRACK; c.drawCircle(q.x, q.y, r - p.strokeWidth / 2, p)
            if (flash > 0) { p.style = Paint.Style.FILL; p.color = Contrast.withAlpha(SettingsStyle.accent, (170 * flash).roundToInt()); c.drawCircle(q.x, q.y, r, p) }
            if (!on && (quiet || kept >= 0)) { p.style = Paint.Style.FILL; p.color = Design.STAGE_FACE_OFF; c.drawCircle(q.x, q.y, r + dp, p) } }
        if (!still) again() }
    private companion object { const val SPREAD = 2.1f }
}

/** The logo, and words its own cursor goes on writing ("for Windows"). The drawing is the brand's own file, never redrawn. */
@SuppressLint("ViewConstructor")
class Lockup(context: Context, high: Float, private val more: String = "", room: Float = 9999f) : View(context) {
    private val dp = resources.displayMetrics.density
    // the cursor is the file's only rectangle: where it moves on, it's drawn here instead, in the same place and size
    private val svg = com.caverock.androidsvg.SVG.getFromString(context.assets.open("brand/inlay-lockup.svg").bufferedReader().use { it.readText() }.let { if (more.isEmpty()) it else it.replace(Regex("<rect[^>]*/>"), "") }); private val box = svg.documentViewBox
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = SettingsStyle.medium; color = Design.STAGE_LOGO_WORDS }; private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SettingsStyle.accent }
    private var h = high * dp; private var typed = more.length; private var since = 0L; /** The file keeps clear room round the logo; on a page its first key stands on the margin. */ private val air get() = logo * AIR; private val logo get() = h * box.width() / box.height()
    private val from get() = logo * CURSOR; private val wide get() = -air + if (more.isEmpty()) logo else from + t.measureText(more) + h * .16f
    init { t.textSize = h * WORDS; if (wide > room * dp) { h *= room * dp / wide; t.textSize = h * WORDS }; contentDescription = "Inlay $more".trim() }
    /** Writes the words again, letter by letter. */
    fun write() { typed = 0; since = android.os.SystemClock.uptimeMillis(); invalidate() }
    override fun onMeasure(w: Int, x: Int) = setMeasuredDimension(wide.roundToInt(), (h * .96f).roundToInt())
    override fun onDraw(c: Canvas) { c.translate(-air, 0f); svg.renderToCanvas(c, RectF(0f, 0f, logo, h)); if (more.isEmpty()) return
        if (since > 0) typed = ((android.os.SystemClock.uptimeMillis() - since - 600) / 85).toInt().coerceIn(0, more.length); val s = more.take(typed); val x = from + h * .07f; c.drawText(s, x, h * BASE, t)
        val e = if (typed == 0) from else x + t.measureText(s) + h * .02f; c.drawRoundRect(e, h * TOP, e + h * THICK, h * FOOT, h, h, bar); if (typed < more.length) postInvalidateOnAnimation() }
    /** From the approved logo with its words (Windows P22): their size beside it, and where its cursor stands. */
    private companion object { const val WORDS = .475f; const val BASE = .7144f; const val CURSOR = .92f; const val TOP = .228f; const val FOOT = .7225f; const val THICK = .047f; const val AIR = .063f }
}
