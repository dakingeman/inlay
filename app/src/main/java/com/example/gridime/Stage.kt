package com.example.gridime

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The stage (1.4): the pages of the welcome and of What's new. Every page is words and ONE thing to look at.
 *
 * A page is only an entry in a list ([StagePage]): its words, its [Hero], and what the buttons do. Where everything
 * stands comes from [StageGrid], so a new update never lays out a page again. Five layouts, no more:
 *  - [Look.SIDE]: the words on the left (with what you hold under them, if the page shows it), one large thing on the right
 *  - [Look.STAGE]: the words above, and below them the keyboard at the size you type on it, the tiles or the list
 *  - [Look.HANDS]: the words and what you type on the left, what you hold on the right, the keyboard across the bottom
 *  - [Look.COVER]: the version, set in keys, and the headlines. The first page of What's new
 *  - [Look.LAST]: one last thing. A few words, and beside them (upright: under them) something that arrives, on one middle line
 * What you hold is always drawn clean: the text and the keyboard stand beside it, never inside its screen.
 */
enum class Look { SIDE, STAGE, HANDS, COVER, LAST }

/** What kind of news a page is. The colour never stands alone: its word is always written. */
enum class News(val word: String, val colour: Int) {
    NEW("New", Design.NEWS_NEW), BETTER("Better", Design.NEWS_BETTER), FIXED("Fixed", Design.NEWS_FIXED), SOON("Coming soon", Design.BRAND_ACCENT)
}

typealias Mark = (c: Canvas, i: Int, cx: Float, cy: Float, u: Float, paint: Paint) -> Unit

class StagePage(
    val title: String,
    val line: String? = null,
    val look: Look = Look.SIDE,
    val news: News? = null,
    /** The names the page goes through, the one showing in your colour. */
    val names: List<String> = emptyList(),
    /** A small drawing before each name (which one, its middle, one dp of it, and the name's own paint). */
    val sign: Mark? = null,
    /** The cover's headlines, each with its sign. */
    val headlines: List<Pair<Mark, String>> = emptyList(),
    /** Another word for how far along ("Typing · 2 of 4"); it can change while the page is up ([StageView.count]). */
    val count: String? = null,
    /** A quiet last word at the foot of the words. */
    val foot: String? = null,
    var keys: List<String> = listOf("{A} Next", "{B} Back"),
    val hero: (Context, KeyboardSettings) -> Hero,
)

/** Where things stand, in dp. The same on every page, so only the picture changes from one to the next. */
class StageGrid(val w: Float, val h: Float) {
    val tall = h > w
    val low = !tall && h < 400
    val narrow = !tall && w < 700
    val edge = if (tall || low) 24f else if (narrow) 32f else 48f
    val top = if (low) 14f else if (tall) 28f else 30f
    val bar = 44f
    val foot = h - bar - (if (low) 12f else if (tall) 20f else 22f)
    private val large = !tall && w >= 900 && h >= 520          // a TV, or a tablet: read from further away
    val title = if (low) 24f else if (tall || narrow) 30f else if (large) 44f else 36f
    val text = if (low) 14f else if (large) 20f else 17f
    val name = if (low) 17f else if (large) 27f else 22f
    val small = if (large) 16f else 14f
    /** Under the small line at the top. */
    val head = top + (if (low) 21f else 28f)
    val inner = w - 2 * edge
    val column = if (tall) inner else inner * (if (low) .42f else .4f)
    companion object { /** The words' room on this screen, before a page is there to ask. */ fun columnOf(a: StageActivity) = a.space().let { StageGrid(it.width, it.height).column } }
}

/** The one thing to look at. It moves by the clock, never faster than it can be followed, and answers the buttons it shows. */
abstract class Hero(context: Context) : FrameLayout(context) {
    protected val dp = resources.displayMetrics.density
    protected val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { setWillNotDraw(false); clipChildren = false; clipToPadding = false }
    protected val now get() = SystemClock.uptimeMillis()
    /** The page around it: names, colours and words follow what it shows. */
    lateinit var page: StageView
    /** Its words stand on the light itself, not on tiles or keys of their own. */
    open val wordy get() = false
    /** Which of the page's names is lit when it opens: yours, not simply the first one. */
    open val first: Int get() = 0
    /** The page is in front: act it out. With [still], show one good moment instead (Android's Remove animations). */
    open fun start(still: Boolean) {}
    open fun stop() { acts.forEach(::removeCallbacks); acts.clear() }
    /** A button went [down] or up. True when it belonged to what this shows. */
    open fun button(code: Int, down: Boolean): Boolean = false
    /** What a press it took sounds like. One press, one sound; a page that plays by itself is silent. */
    enum class Sound { NONE, MOVE, KEY }
    open fun sound(code: Int) = Sound.MOVE
    /** A finger on one of the page's names, or on the picture itself. True when that changed something. */
    open fun pick(i: Int): Boolean = false
    open fun touched(x: Float, y: Float): Boolean = false
    /** Height the picture wants at [w] dp, for [Look.STAGE] (0: whatever there is). */
    open fun wants(w: Float): Float = 0f
    /** What you hold, if the page shows it. Yours: your device, your buttons ([StageView] gives it its place). */
    open val hands: DevicePictureView? = null
    /** Another device than yours in that picture (what a PC is played with). */
    open val holds: DeviceKind? = null
    /** This page is about the device itself, not a button on it: a tall one is seen whole. */
    open val wholeDevice get() = false
    /** The picture of what you hold is still moving in for this long: a page that plays by itself waits for it, once. */
    var lead = 0L
    protected fun afterLead(ms: Long): Long = maxOf(ms, lead).also { lead = 0L }
    /** The large line that is being typed ([Look.HANDS]). */
    open val typing: View? = null
    /** Takes the title's place (a name that writes itself). */
    open val sign: View? = null
    /** Several short turns on one page: how many ([StageSteps] shows where you are). */
    open val turns: Int get() = 0
    /** The sticks moved. True when that belonged to what this shows. */
    open fun sticks(e: MotionEvent): Boolean = false

    private val acts = ArrayList<Runnable>()
    protected fun after(ms: Long, act: () -> Unit) { val r = object : Runnable { override fun run() { acts -= this; act() } }; acts += r; postDelayed(r, ms) }
    /** Each act after its pause, then round again. */
    protected fun loop(vararg steps: Pair<Long, () -> Unit>) {
        fun run(i: Int) { after(steps[i].first) { steps[i].second(); run((i + 1) % steps.size) } }
        run(0)
    }
    /** 0 to 1 over [ms] since [from], gently at both ends. */
    protected fun eased(from: Long, ms: Long): Float { val x = ((now - from) / ms.toFloat()).coerceIn(0f, 1f); return x * x * (3 - 2 * x) }
    protected fun again() = postInvalidateOnAnimation()
}

/**
 * The names a page goes through: the one showing is filled in your colour, as on the keyboard's own switch.
 * Side by side they share one track; under each other each stands by itself.
 */
@SuppressLint("ViewConstructor")
class StageNames(context: Context, val names: List<String>, size: Float, val across: Boolean, val room: Float, private val sign: Mark? = null) : View(context) {
    private val dp = resources.displayMetrics.density
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = SettingsStyle.medium; textSize = size * dp }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val u get() = t.textSize / 20f
    private val pad get() = t.textSize * .92f
    private val lead get() = if (sign == null) 0f else (WaySign.WIDTH + 9) * u
    private val high get() = t.textSize * if (across) 2f else 1.9f
    private val edge get() = if (across) t.textSize * .22f else 0f
    /** How far the filled shape stands out to the left of the words. */
    val out get() = pad / dp
    var on = 0; private set; private var was = -1; private var since = 0L
    var lit = SettingsStyle.accent; var quiet = if (across) quietInk(SettingsStyle.accent) else Design.LIGHT_TEXT_SECONDARY
    init { if (across) while (wide() > room * dp && t.textSize > 10 * dp) t.textSize -= dp / 2 }
    private fun part(n: String) = t.measureText(n) + lead + 2 * pad
    private fun wide() = names.sumOf { part(it).toDouble() }.toFloat() + 2 * edge
    /** Where the filled shape is between two names, when what they stand for moves too ([FewerHero]); below 0 it goes from one to the next by itself. */
    private var place = -1f
    fun slide(to: Float) { if (to == place) return; place = to; on = to.roundToInt(); was = -1; since = 0L; invalidate() }
    fun nameAt(x: Float, y: Float): Int { if (!across) return (y / high).toInt().coerceIn(names.indices); var to = edge; names.forEachIndexed { i, n -> to += part(n); if (x < to) return i }; return names.lastIndex }
    /** The name that is lit. [now]: it was so from the start, so nothing changes in front of you. */
    fun show(i: Int, now: Boolean = false) { if (i == on) return; place = -1f; was = if (now) -1 else on; on = i; since = if (now) 0L else SystemClock.uptimeMillis(); invalidate() }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((if (across) wide() else names.maxOf(::part)).roundToInt() + 2, ((high + 2 * edge) * (if (across) 1 else names.size)).roundToInt() + 2)
    override fun onDraw(c: Canvas) { val f = ((SystemClock.uptimeMillis() - since) / 110f).coerceIn(0f, 1f); var x = edge; val h = height - 2f
        p.style = Paint.Style.FILL
        if (across) { p.color = Contrast.withAlpha(quiet, Design.STAGE_TRACK); c.drawRoundRect(0f, 0f, width - 1f, h, h / 2, h / 2, p) }
        if (place >= 0f) { val i = place.toInt().coerceAtMost(names.size - 2); val f1 = place - i; val a = if (across) edge + names.take(i).sumOf { part(it).toDouble() }.toFloat() else 0f; val wide = part(names[i])
            val l = if (across) a + wide * f1 else 0f; val r = if (across) a + wide + part(names[i + 1]) * f1 else wide + (part(names[i + 1]) - wide) * f1; val y = if (across) edge else (i + f1) * high
            p.color = lit; c.drawRoundRect(l, y, r, y + high, high / 2, high / 2, p)
            // the words change colour exactly where the shape is, so they can be read at every moment
            write(c) { quiet }; shape.rewind(); shape.addRoundRect(l, y, r, y + high, high / 2, high / 2, Path.Direction.CW); val s = c.save(); c.clipPath(shape); write(c) { Contrast.inkFor(lit) }; c.restoreToCount(s); return }
        names.forEachIndexed { i, n -> val w = part(n); val a = if (i == on) .55f + .45f * f else if (i == was) .45f * (1 - f) else 0f          // the new one is there in the very first frame
            val top = if (across) edge else i * high
            if (a > 0) { p.color = Contrast.withAlpha(lit, (255 * a).roundToInt()); c.drawRoundRect(x, top, x + w, top + high, high / 2, high / 2, p) }
            if (across) x += w }
        write(c) { if (it == on) Contrast.inkFor(lit) else quiet }
        if (f < 1) postInvalidateOnAnimation() }
    private val shape = Path()
    private fun write(c: Canvas, ink: (Int) -> Int) { var x = edge; names.forEachIndexed { i, n -> val y = (if (across) edge else i * high) + high / 2; t.color = ink(i)
        sign?.invoke(c, i, x + pad + WaySign.WIDTH / 2 * u, y, u, t); c.drawText(n, x + pad + lead, y - (t.ascent() + t.descent()) / 2, t); if (across) x += part(n) } }
    companion object { /** The names that aren't lit, on their track: it is a little lighter than the light it lies on, so they are too. */
        fun quietInk(accent: Int): Int = Contrast.accentOn(Design.LIGHT_TEXT_SECONDARY, Contrast.over(Contrast.withAlpha(Design.LIGHT_TEXT_SECONDARY, Design.STAGE_TRACK + 6), Backdrop.peak(accent)), min = 4.6) }
}

/** The cover's headlines: a sign and a few words each, one under the other. */
@SuppressLint("ViewConstructor")
class StageLines(context: Context, private val lines: List<Pair<Mark, String>>, size: Float, room: Float) : View(context) {
    private val dp = resources.displayMetrics.density
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = SettingsStyle.medium; textSize = size * dp; color = Design.TEXT_PRIMARY }
    private val s = Paint(Paint.ANTI_ALIAS_FLAG); private val lead get() = t.textSize * 2f; private val step get() = t.textSize * 1.86f
    init { while (wide() > room * dp && t.textSize > 10 * dp) t.textSize -= dp / 2 }
    private fun wide() = lines.maxOf { t.measureText(it.second) } + lead
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(wide().roundToInt() + 2, (step * lines.size).roundToInt())
    override fun onDraw(c: Canvas) = lines.forEachIndexed { i, (m, words) -> val y = step * (i + .5f); s.reset(); s.isAntiAlias = true; s.color = SettingsStyle.accent; m(c, i, t.textSize * .62f, y, t.textSize / 20f, s); c.drawText(words, lead, y - (t.ascent() + t.descent()) / 2, t) }
}
internal fun mix(a: Int, b: Int, f: Float) = android.animation.ArgbEvaluator().evaluate(f.coerceIn(0f, 1f), a, b) as Int

/** The buttons a page asks for, large; each one lights while it's down. */
@SuppressLint("ViewConstructor")
class StageCue(context: Context, val buttons: List<ControllerButton>, style: ButtonStyle, size: Float) : View(context) {
    private val dp = resources.displayMetrics.density
    private val pen = BadgePainter(dp).apply { this.style = style; scale = size }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val gap = 9 * dp * size / 2
    var down = emptySet<ControllerButton>(); set(v) { if (field != v) { field = v; invalidate() } }
    var ink = Design.LIGHT_TEXT_SECONDARY
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((buttons.sumOf { pen.width(it, real = true).toDouble() }.toFloat() + (gap * 2 + 9 * dp) * (buttons.size - 1) + 4 * dp).roundToInt(), (pen.height + 4 * dp).roundToInt())
    override fun onDraw(c: Canvas) { var x = 2 * dp; val y = height / 2f
        buttons.forEachIndexed { i, b ->
            if (i > 0) { p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = Design.STROKE_ICON * dp; p.color = ink; val m = x + gap + 4.5f * dp; c.drawLine(m - 4.5f * dp, y, m + 4.5f * dp, y, p); c.drawLine(m, y - 4.5f * dp, m, y + 4.5f * dp, p); x += gap * 2 + 9 * dp }
            val w = pen.width(b, real = true); pen.draw(c, b, x, y, real = true)
            if (b in down) { val r = RectF(x, y - pen.height / 2, x + w, y + pen.height / 2); p.style = Paint.Style.FILL; p.color = Contrast.withAlpha(SettingsStyle.accent, Design.STAGE_CUE_LIT); c.drawRoundRect(r, r.height() / 2, r.height() / 2, p); p.style = Paint.Style.STROKE; p.strokeWidth = Design.STROKE_FOCUS * dp; p.color = SettingsStyle.accent; c.drawRoundRect(r, r.height() / 2, r.height() / 2, p) }
            x += w } }
}

/** The light behind everything. A theme can take the whole page: its colour spreads from one point, as it does on the keyboard. */
class StageGround(context: Context) : View(context) {
    private val base = Backdrop(SettingsStyle.accent)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val cut = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val dp = resources.displayMetrics.density
    private var tone: Tone? = null; private var was: Tone? = null; private var since = 0L; private var ox = 0f; private var oy = 0f
    val plain get() = tone == null
    /** Where the page's words and device are. */
    internal fun calm(c: Calm) { if (c == base.calm) return; base.calm = c; invalidate() }
    internal val calmForCheck get() = base.calm
    val part get() = if (since == 0L) 1f else ((SystemClock.uptimeMillis() - since) / Design.LIGHT_WAVE.toFloat()).coerceIn(0f, 1f)
    fun take(t: Tone?, x: Float, y: Float, at: Long = SystemClock.uptimeMillis()) { if (t === tone) return; was = tone; tone = t; ox = x; oy = y; since = at; invalidate() }
    override fun onSizeChanged(w: Int, h: Int, a: Int, b: Int) = base.setBounds(0, 0, w, h)
    /** Inlay's own light wanders, slowly: the next moment of it is painted beside everything else, then shown. */
    private val onward: Runnable = Runnable { base.onward { invalidate() } }
    private val roams = WhatsNew.motionAllowed()
    private fun fill(c: Canvas, t: Tone?) {
        if (t == null) { base.wanders = roams && drifts; return base.draw(c) }
        p.color = t.background; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        if (t.look?.pattern == RetroLook.Pattern.GRID) { p.color = t.look.patternColour; val g = GRID * dp; var x = g / 2; while (x < width) { c.drawRect(x, 0f, x + dp, height.toFloat(), p); x += g }; var y = g / 2; while (y < height) { c.drawRect(0f, y, width.toFloat(), y + dp, p); y += g } }
    }
    override fun onDraw(c: Canvas) {
        val f = part; if (f >= 1f) { fill(c, tone); if (tone == null && roams && drifts) { removeCallbacks(onward); postDelayed(onward, if (base.turns) 0L else if (base.settles) Design.STAGE_DRIFT_STEP / 2 else Design.STAGE_DRIFT_STEP) }; return }
        fill(c, was)
        val soft = SOFT * dp; val r = (hypot(maxOf(ox, width - ox), maxOf(oy, height - oy)) + soft) * f
        val s = c.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null); fill(c, tone)
        cut.shader = RadialGradient(ox, oy, r.coerceAtLeast(1f), intArrayOf(Color.BLACK, Color.BLACK, Color.TRANSPARENT), floatArrayOf(0f, (1 - soft / r.coerceAtLeast(1f)).coerceIn(0f, 1f), 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), cut); c.restoreToCount(s); postInvalidateOnAnimation()
    }
    companion object { private const val GRID = 22f; private const val SOFT = 190f; /** Off for the checks that compare two pictures. */ internal var drifts = true }
}

/** Where you are in a round: a short bar for every turn. Done and doing are in your colour, the rest wait. */
@SuppressLint("ViewConstructor")
class StageSteps(context: Context, private val of: Int, size: Float) : View(context) {
    private val u = size * resources.displayMetrics.density / 14f; private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var at = 0; set(v) { if (field == v) return; field = v; since = SystemClock.uptimeMillis(); invalidate() }
    private var since = 0L
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(((WIDE + GAP) * of * u - GAP * u).roundToInt(), (17 * u).roundToInt())
    override fun onDraw(c: Canvas) { val f = ((SystemClock.uptimeMillis() - since) / Design.MOTION_GUIDE.toFloat()).coerceIn(0f, 1f); val y = (height - HIGH * u) / 2; val r = HIGH * u / 2
        for (i in 0 until of) { val x = i * (WIDE + GAP) * u; p.color = Design.STAGE_TILE_EDGE; c.drawRoundRect(x, y, x + WIDE * u, y + HIGH * u, r, r, p)
            if (i <= at) { p.color = SettingsStyle.accent; c.drawRoundRect(x, y, x + WIDE * u * (if (i == at) .4f + .6f * f else 1f), y + HIGH * u, r, r, p) } }
        if (f < 1f) postInvalidateOnAnimation() }
    private companion object { const val WIDE = 18f; const val GAP = 5f; const val HIGH = 4f }
}

/** One page, laid out. */
@SuppressLint("ViewConstructor")
class StageView(val host: Activity, val page: StagePage, at: Int, of: Int, val settings: KeyboardSettings, private val whatsNew: Boolean, val room: android.util.SizeF) : FrameLayout(host) {
    private val dp = resources.displayMetrics.density
    val grid = StageGrid(room.width, room.height)
    val ground = StageGround(host)
    val hero = page.hero(host, settings).also { it.page = this }
    private val style = settings.shownButtonStyle
    private val words = ArrayList<Pair<TextView, Boolean>>()          // and whether it's a quiet one
    var names: StageNames? = null; private set
    var line: View? = null; private set
    var heading: TextView? = null; private set
    private var lineSize = 0f; private var lineRoom = 0f; private var lineHigh = 0f
    var count: TextView? = null; private set
    var steps: StageSteps? = null; private set
    /** Other words in the same place, with buttons in them or not. [good]: in your colour, something went right. */
    fun say(title: String?, words: String?, good: Boolean = false) { title?.let { heading?.text = it }
        words?.let { w -> val old = line ?: return@let; val v = snug(w); if (good) (v as? TextView)?.setTextColor(TutorialActivity.labelColor(SettingsStyle.accent, false)); addView(v, indexOfChild(old), old.layoutParams); removeView(old); this.words.removeAll { it.first === old }; line = v } }
    val bar = ControlBar(host).apply { ink = Design.LIGHT_TEXT_SECONDARY; show(style, if (Controls.of(host, settings).remote) page.keys.map { it.replace("{A}", "OK").replace("{B} Back", "Back").replace("{B} Close", "Back closes").replace("{L1} {R1}", "Up and down") } else page.keys) }

    init { clipChildren = false; addView(ground, LayoutParams(-1, -1)); build(at, of) }

    // ---- Lighting up: the page's own things come up to full light. What stays the same (the ground and the buttons below) doesn't blink.
    private var lit = 0L
    /** Where the last page had its keyboard: the same one in the same place just stays, it doesn't go dark and come back. */
    private var stays: android.graphics.Rect? = null
    fun light(from: StageView) { lit = SystemClock.uptimeMillis(); stays = from.keyboard().takeIf { from.ground.plain && ground.plain }; invalidate() }
    private fun stayed(): Boolean { val a = stays ?: return false; val b = keyboard() ?: return false; return maxOf(kotlin.math.abs(a.left - b.left), kotlin.math.abs(a.top - b.top), kotlin.math.abs(a.right - b.right), kotlin.math.abs(a.bottom - b.bottom)) <= 2 }          // (a pixel of rounding is the same place)
    private fun keyboard() = (hero as? BoardHero)?.takeIf { it.edged && it.width > 0 }?.let { h -> android.graphics.Rect(0, 0, h.kb.width, h.kb.height).apply { offset(h.left + h.kb.left, h.top + h.kb.top) } }
    override fun drawChild(c: Canvas, v: View, time: Long): Boolean {
        if (lit == 0L || v === ground || v === bar || v === hero && stayed()) return super.drawChild(c, v, time)
        val f = (SystemClock.uptimeMillis() - lit) / Design.MOTION_STAGE.toFloat(); if (f >= 1f) { lit = 0L; return super.drawChild(c, v, time) }
        val s = c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * (Design.STAGE_FIRST + (1 - Design.STAGE_FIRST) * f)).roundToInt()); val more = super.drawChild(c, v, time); c.restoreToCount(s); postInvalidateOnAnimation(); return more
    }

    /** The light is calm behind the words as one group, behind what you hold, and along the edges where the small line and the buttons are. */
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(changed, l, t, r, b); val w = width.toFloat(); val h = height.toFloat(); if (w <= 0 || h <= 0) return
        val small = listOfNotNull(count, steps, kind); val hands = hero.hands; val words = android.graphics.RectF(); val groups = ArrayList<android.graphics.RectF>()
        for (i in 0 until childCount) { val v = getChildAt(i); if (v === ground || v === bar || v === hero && !hero.wordy || v === asks || v in small || v.visibility != VISIBLE || v.width == 0) continue; val q = android.graphics.RectF(v.left / w, v.top / h, (v.left + inked(v)) / w, v.bottom / h)
            if (v === hero) groups += q else if (v === hands) groups += hands.drawnRect()?.let { android.graphics.RectF((v.left + it.left) / w, (v.top + it.top) / h, (v.left + it.right) / w, (v.top + it.bottom) / h) } ?: q else words.union(q) }
        if (!words.isEmpty) groups.add(0, words); ground.calm(Calm(groups, (small.maxOfOrNull { it.bottom } ?: 0) / h * Calm.BAND, bar.height / h * Calm.BAND, if (page.look == Look.LAST) Calm.DAY else Calm.MUCH)) }
    /** How far its words really go: a line of them is as wide as its room. */
    private fun inked(v: View) = (v as? TextView)?.layout?.let { l -> (0 until l.lineCount).maxOf { l.getLineRight(it) } } ?: v.width.toFloat()
    private var kind: View? = null; /** Large buttons bring their own ground: a dark place round them only looks like a smudge. */ internal var asks: View? = null; private set

    private fun px(v: Float) = (v * dp).roundToInt()
    private fun <T : View> put(v: T, x: Float, y: Float, w: Float, h: Float): T { addView(v, LayoutParams(if (w < 0) -2 else px(w), if (h < 0) -2 else px(h)).apply { leftMargin = px(x); topMargin = px(y) }); return v }
    private fun tall(v: View, w: Float): Float { v.measure(MeasureSpec.makeMeasureSpec(px(w), MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED); return v.measuredHeight / dp }
    private fun wide(v: View): Float { v.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED); return v.measuredWidth / dp }

    private fun text(s: String, size: Float, quiet: Boolean, medium: Boolean, lines: Int) = TextView(host).apply {
        text = s; textSize = size; typeface = if (medium) SettingsStyle.medium else SettingsStyle.regular
        setTextColor(if (quiet) Design.LIGHT_TEXT_SECONDARY else Design.TEXT_PRIMARY); includeFontPadding = false; maxLines = lines; breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED
        setLineSpacing(0f, if (size > 22) .93f else 1.24f); if (size > 22) letterSpacing = -.012f; tag = WORDS; words += this to quiet }
    /** The line under the title: plain words, or words with buttons in them. */
    private fun sentence(s: String, size: Float, w: Float, lines: Int = 3): View = if ('{' !in s) text(s, size, true, false, lines)
        else BadgeLineView(host, HintText.parse(s), style, size, Design.LIGHT_TEXT_SECONDARY, Design.BADGE_ROW, wrap = true).apply { tag = WORDS }

    /** The same, a little smaller where a long one would reach what's under it. */
    private fun snug(s: String): View { var size = lineSize; var v = sentence(s, size, lineRoom); while (lineHigh > 0 && size > 11 && tall(v, lineRoom) > lineHigh) { size -= 1; v = sentence(s, size, lineRoom) }; return v }

    private fun build(at: Int, of: Int) { val g = grid; val held = hero.hands
        val title = text(page.title, if (page.look == Look.HANDS) g.title * .84f else if (page.look == Look.COVER) g.title * (if (g.low) 1.2f else 1.4f) else g.title, false, true, if (page.look == Look.HANDS) 1 else 3); heading = title; val top = hero.sign ?: title
        // The small line: what kind of news, and how far along
        if (page.look != Look.COVER) { var x = g.edge
            page.news?.let { n -> val k = StageKind(host, n, g.small); kind = k; put(k, x, g.top, -1f, -1f); x += wide(k) + 14 }
            if (hero.turns > 1) { val s = StageSteps(host, hero.turns, g.small); steps = s; put(s, x, g.top + 1, -1f, -1f); x += wide(s) + 12 }
            val n = text(page.count ?: "$at of $of", g.small, true, false, 1); if (page.count != null || at <= of) { count = n; put(n, if (whatsNew && page.look != Look.HANDS) g.w - g.edge - wide(n) else x, g.top + 1, -1f, -1f) }
        }
        when (page.look) {
            Look.COVER -> { put(hero, 0f, 0f, g.w, g.h - g.bar); val room = if (g.tall) g.inner else g.inner * (if (g.low) .46f else .42f)
                val logo = Lockup(host, if (g.low) 38f else if (g.tall) 52f else 58f); val lines = StageLines(host, page.headlines, if (g.low) 14f else if (g.tall) 17f else g.text, room)
                val lh = tall(lines, 999f); val th = tall(title, room); val y = g.foot - lh - (if (g.low) 0 else 4); val ty = y - th - (if (g.low) 8 else 18)
                put(lines, g.edge, y, -1f, -1f); put(title, g.edge - 2, ty, room, -1f); put(logo, g.edge, if (g.tall) ty - tall(logo, 999f) - 12 else g.top + (if (g.low) 4 else 14), -1f, -1f) }
            Look.HANDS -> { val say = hero.typing!!; val sh = if (g.low) 38f else if (g.tall) 62f else if (g.h > 500) 78f else 56f; val gap = if (g.low) 5f else 9f
                // The words come first (two lines of them where it's narrow), what you type next, and the keyboard gets the rest.
                val above = tall(title, g.inner) + (if (g.low) 3 else 7) + tall(sentence("Hold ${JobHints.t(Job.TYPE)} on", if (g.low) 14f else g.text, g.inner), g.inner) + 8 + sh + gap
                val kh = minOf(hero.wants(g.inner), g.foot - g.head - above, (g.foot - g.head) * (if (g.tall) .5f else .66f)); val kt = g.foot - kh; put(hero, g.edge, kt, g.inner, kh)
                val st = kt - sh - gap
                var tw = g.inner; var ty = g.head
                held?.let { v -> val gapUnder = if (g.low) 9f else 20f; val f = fit(v, if (g.tall) g.inner else g.inner * .36f, if (g.tall) (st - g.head) * .5f else kt - g.top - gapUnder)
                    // over the middle of the keyboard's right half, with the same room above it as below: a place of its own, not pushed into the corner
                    if (g.tall) f.put(g.w / 2, st - 14 - f.high / 2) else { val x = minOf(g.edge + g.inner * RIGHT_HALF, g.w - g.edge - f.wide / 2); f.put(x, (g.top + kt - gapUnder) / 2); tw = x - f.wide / 2 - g.edge - (if (g.low) 14 else 26) } }
                while (wide(title) > tw && title.textSize > px(g.title * .6f)) title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, title.textSize - dp / 2)
                lineSize = if (g.low) 14f else g.text; lineRoom = tw; put(title, g.edge, ty, tw, -1f); ty += tall(title, tw) + (if (g.low) 3 else 7)
                lineHigh = st - ty; val l = snug(page.line!!); line = l; put(l, g.edge, ty, tw, -1f); put(say, g.edge - 4, st, if (g.tall) g.inner else tw, sh) }
            Look.STAGE -> {
                // The words, then the switch and its shortcut in one row of their own, then the picture. Never beside the title: each has its own room.
                val cue = (hero as? Asks)?.asks(g, style)?.takeIf { hero !is WaysHero || hero.teaches }; val cw = cue?.let { wide(it) } ?: 0f; asks = cue
                val row = page.names.takeIf { it.isNotEmpty() }?.let { StageNames(host, it, if (g.tall) 17f else if (g.low) 14f else g.name - 4, true, if (g.tall || cue == null) g.inner else g.inner - cw - 20, page.sign) }; names = row
                put(title, g.edge, g.head, g.inner, -1f); var y = g.head + tall(title, g.inner); lineSize = g.text; lineRoom = g.inner
                if (!(g.low && row != null)) page.line?.let { val l = sentence(it, g.text, g.inner); line = l; y += if (g.low) 5 else 9; put(l, g.edge, y, g.inner, -1f); y += tall(l, g.inner) }
                val big = hero.wants(g.inner); val rh = maxOf(row?.let { tall(it, 999f) } ?: 0f, if (g.tall) 0f else cue?.let { tall(it, 999f) } ?: 0f)
                val ch = if (g.tall && cue != null) tall(cue, 999f) + 16 else 0f
                val space = g.foot - y - ch - (if (row == null) (if (g.low) 10f else 22f) else rh + (if (g.low) 12f else if (g.tall) 24f else 16f)); val hh = if (big > 0) minOf(big, space) else space
                put(hero, g.edge, g.foot - hh, g.inner, hh)
                val mid = if (g.tall) g.foot - hh - 26 - rh / 2 else y + (g.foot - hh - y) * .5f; if (g.tall && cue != null) put(cue, (g.w - cw) / 2, mid - rh / 2 - ch, -1f, -1f)
                row?.let { put(it, if (g.tall) (g.w - wide(it)) / 2 else g.edge, mid - tall(it, 999f) / 2, -1f, -1f) }; if (!g.tall && cue != null) put(cue, g.w - g.edge - cw, mid - tall(cue, 999f) / 2, -1f, -1f) }
            Look.LAST -> { var size = g.title * (if (g.low) 1.1f else 1.2f); title.maxLines = 2; title.textSize = size; while (size > g.title * .8f) { tall(title, g.column); if (title.lineCount == 1) break; size -= .5f; title.textSize = size }
                val l = page.line?.let { sentence(it, g.text * (if (g.low) 1f else 1.06f), g.column, 4) }?.also { (it as? TextView)?.setLineSpacing(0f, 1.1f) }; val f = page.foot?.let { text(it, if (g.low) 13f else g.small, true, false, 3) }; line = l; lineSize = g.text; lineRoom = g.column
                val gap = if (g.low) 6f else 9f; val th = tall(title, g.column); val lh = l?.let { tall(it, g.column) + gap } ?: 0f; val fh = f?.let { tall(it, g.column) + gap } ?: 0f; val high = th + lh + fh
                // side by side both stand on the middle of the free room; upright the words come first, and the two of them stand there as one group
                val from = maxOf(g.head, g.top + 1 + (count?.let { tall(it, 999f) } ?: 0f) + 6); val area = g.foot - from; val under = if (g.tall) area - high - 30 else area; val want = if (g.tall) minOf(hero.wants(g.inner), under) else under; var y = from + (if (g.tall) (area - high - 30 - want) * .42f else (area - high) / 2)
                val x = g.edge + g.column + (if (g.low) 16 else 32); if (g.tall) put(hero, g.edge, y + high + 30, g.inner, want) else put(hero, x, from, g.w - g.edge - x, area)
                put(title, g.edge, y, g.column, -1f); y += th; l?.let { put(it, g.edge, y + gap, g.column, -1f); y += lh }; f?.let { put(it, g.edge, y + gap, g.column, -1f) } }
            Look.SIDE -> { while (hero.sign == null && title.textSize > px(g.title * .74f)) { tall(title, g.column); if (title.lineCount <= 2) break; title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, title.textSize - dp / 2) }
                put(top, g.edge, g.head, g.column, -1f); var y = g.head + tall(top, g.column); lineSize = g.text; lineRoom = g.column
                page.line?.let { val l = sentence(it, g.text, g.column, 4); line = l; y += if (g.low) 6 else 12; put(l, g.edge, y, g.column, -1f); y += tall(l, g.column) }
                var foot = g.foot
                // with the words it belongs to, so what you hold stands alone under them
                page.foot?.let { val f = text(it, if (g.low) 13f else g.small, true, false, 3); y += if (g.low) 7 else 12; put(f, g.edge, y, g.column, -1f); y += tall(f, g.column) }
                if (page.names.isNotEmpty()) { val n = StageNames(host, page.names, if (g.tall) 18f else g.name, g.tall, g.inner); names = n; val nh = tall(n, 999f); put(n, if (g.tall) (g.w - wide(n)) / 2 else g.edge, foot - nh, -1f, -1f); foot -= nh + 10 }
                // centred under the words, and in the room that is left there
                held?.let { v -> val f = fit(v, if (g.tall) g.inner * .7f else g.column * .92f, if (g.tall) (foot - y) * .3f else minOf(foot - y - (if (g.low) 10 else 34), g.column * .6f)); f.put(if (g.tall) g.w / 2 else g.edge + g.column / 2, if (g.tall) foot - f.high / 2 else maxOf((y + (if (g.low) 10 else 20) + foot) / 2, y + 10 + f.high / 2)); if (g.tall) foot -= f.high + 12 }
                if (g.tall) put(hero, g.edge, y + 20, g.inner, foot - y - 32)
                else { val x = g.edge + g.column + (if (g.low) 16 else 32); val t = if (whatsNew) g.head else g.top + (if (g.low) 0 else 6); put(hero, x, t, g.w - g.edge - x, g.foot - t) } }
        }
        put(bar, 0f, g.h - g.bar, g.w, g.bar)
    }
    /** What you hold, as large as it can be in this room, in dp. */
    private fun fit(v: DevicePictureView, w: Float, h: Float): Held { val c = Controls.of(host, settings); v.tallBoost = false; v.inkScale = Design.STAGE_DEVICE_LINE; v.goClose(!hero.wholeDevice && DevicePicture.closeUps); v.show(hero.holds ?: c.kind, style, c.sticks || hero.holds != null); val a = v.aspectRatio; val ink = v.inkShare(); val hh = minOf(h / ink.height(), w / (a * ink.width())); v.maxHeightDp = hh + 1; return Held(v, hh * a, hh, ink) }
    /** A device picture's place, by what is drawn (its file has empty room round it, more on one side than the other). */
    private inner class Held(val v: DevicePictureView, val w: Float, val h: Float, val ink: android.graphics.RectF) { val wide = w * ink.width(); val high = h * ink.height()
        fun put(cx: Float, cy: Float) { put(v, cx - w * ink.centerX(), cy - h * ink.centerY(), w, h) } }
    /** The page in a theme's own colours (null: Inlay's). */
    fun wear(t: Tone?, x: Float, y: Float) {
        val ink = if (t == null) Design.TEXT_PRIMARY else t.look?.inks?.get(KeyType.CHAR) ?: Contrast.inkFor(t.background); val lit = t?.ownHighlight ?: SettingsStyle.accent
        val quiet = if (t == null) Design.LIGHT_TEXT_SECONDARY else Contrast.over(Contrast.withAlpha(ink, Design.STAGE_QUIET), t.background)
        ground.take(t, x, y); val from = words.map { it.first.currentTextColor }; val t0 = SystemClock.uptimeMillis(); val n = names; val l0 = n?.lit ?: 0; val q0 = n?.quiet ?: 0
        val step = object : Runnable { override fun run() { val f = ((SystemClock.uptimeMillis() - t0) / (Design.LIGHT_WAVE * .8f)).coerceIn(0f, 1f)
            words.forEachIndexed { i, (v, q) -> v.setTextColor(mix(from[i], if (q) quiet else ink, f)) }; n?.lit = mix(l0, lit, f); n?.quiet = mix(q0, if (t == null && n.across) StageNames.quietInk(lit) else quiet, f); n?.invalidate(); if (f < 1) postDelayed(this, 16) } }
        step.run()
    }
    companion object { const val WORDS = "words"; /** Where the middle of the keyboard's right half is, across the page. */ private const val RIGHT_HALF = .78f }
}
/** A picture that asks for buttons of its own: they stand large beside the line that says so. */
interface Asks { fun asks(g: StageGrid, style: ButtonStyle): View }

/** The kind of news: a dot in its colour and its word. */
@SuppressLint("ViewConstructor")
class StageKind(context: Context, private val news: News, size: Float) : View(context) {
    private val dp = resources.displayMetrics.density; private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = SettingsStyle.medium; textSize = size * dp; color = news.colour }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((t.measureText(news.word) + 16 * dp).roundToInt(), (19 * dp).roundToInt())
    override fun onDraw(c: Canvas) { val y = height / 2f; c.drawCircle(4 * dp, y, 4 * dp, t); c.drawText(news.word, 15 * dp, y - (t.ascent() + t.descent()) / 2, t) }
}

/** Shows the pages, one at a time, and hands the buttons round: first to the picture, then to the page. */
abstract class StageActivity : Activity() {
    protected lateinit var settings: KeyboardSettings
    protected lateinit var feedback: Feedback
    protected abstract val whatsNew: Boolean
    protected var pages: List<StagePage> = emptyList()
    protected var at = 0
    internal fun pagesForCheck() = pages
    private lateinit var root: FrameLayout
    internal var shown: StageView? = null; private set
    protected open val counted: Int get() = pages.size
    /** The two-screen handheld is up close already, on the page you came from. */
    private var near = false

    /** The screen as it is, for what the keyboard can do here: these pages are drawn bigger, which makes the screen look narrower than it is. */
    internal lateinit var real: Context; private set
    override fun attachBaseContext(base: Context) { real = base; super.attachBaseContext(TourScale.wrap(base)) }
    override fun onCreate(saved: Bundle?) { setTheme(android.R.style.Theme_Material_NoActionBar_Fullscreen); super.onCreate(saved)
        Palette.init(this); SettingsStyle.init(this); settings = KeyboardSettings.load(this); JobHints.apply(settings); JobHints.sticks = Controls.of(this, settings).sticks; ButtonRoles.apply(settings); SettingsStyle.accent = settings.activeAccent
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC; feedback = Feedback(this).apply { update(settings) }
        window.setBackgroundDrawable(ColorDrawable(SettingsStyle.background)); root = FrameLayout(this); if (whatsNew) root.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS; setContentView(root); fullScreen(); root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> root.post { if (!isFinishing) refit() } }
        at = saved?.getInt(KEY) ?: 0; pages = make(); at = at.coerceIn(0, pages.lastIndex); show(at, light = false)
        // Android 16 no longer sends Back as a button, as in Settings (the manifest asks for the button as long as Android still lets it, so a remote can hold it)
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { val t = SystemClock.uptimeMillis(); for (what in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) dispatchKeyEvent(KeyEvent(t, t, what, KeyEvent.KEYCODE_BACK, 0)) } }
    /** The pages for this device: nothing it can't do is ever shown. */
    protected abstract fun make(): List<StagePage>
    protected abstract fun done()
    protected open fun counts(i: Int) = i + 1

    /** The next page is there in the first frame and lights up ([StageView.light]); two pages are never on top of each other. */
    protected fun show(i: Int, light: Boolean = true) { at = i; val old = shown; old?.hero?.stop()
        val v = StageView(this, pages[i], counts(i), counted, settings, whatsNew, room()); shown = v; v.bar.hold = hold; v.bar.holdLine = skip.replace("skip", "close"); v.names?.show(v.hero.first, now = true)
        val still = !WhatsNew.motionAllowed(); if (light && old != null && !still) v.light(old)
        // The first page with your buttons shows the whole two-screen handheld for a moment and goes in to them, once; from then on it's there already
        v.hero.hands?.takeIf { it.kind == DeviceKind.DUAL }?.let { if (it.close && !near && !still) { it.goClose(false); it.goClose(true, glide = true, rest = LOOK); v.hero.lead = it.glideLeft + 200 }; near = it.close }
        root.removeAllViews(); root.addView(v, ViewGroup.LayoutParams(-1, -1))
        // ready before it is first seen: what a page sets up never pops in a frame later
        var begun = false; fun begin() { if (!begun) { begun = true; if (shown === v) v.hero.start(still) } }
        v.viewTreeObserver.let { o -> o.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener { override fun onPreDraw(): Boolean { (if (o.isAlive) o else v.viewTreeObserver).removeOnPreDrawListener(this); if (begun || shown !== v) return true; begin(); return !v.isLayoutRequested } }) }
        v.post { if (v.isLaidOut) begin() else v.post { begin() } } }
    /**
     * The room there really is, in dp. Not what the configuration says: on Android 14 and older that leaves out the bars,
     * and these pages hide them (the Odin says 421 high and shows 469).
     */
    internal fun space() = room()
    private fun room(): android.util.SizeF { val dp = resources.displayMetrics.density
        if (root.isLaidOut && root.width > 0) return android.util.SizeF((root.width - root.paddingLeft - root.paddingRight) / dp, (root.height - root.paddingTop - root.paddingBottom) / dp)
        if (Build.VERSION.SDK_INT >= 30) { val m = windowManager.currentWindowMetrics; val cut = m.windowInsets.displayCutout; return android.util.SizeF((m.bounds.width() - (cut?.safeInsetLeft ?: 0) - (cut?.safeInsetRight ?: 0)) / dp, (m.bounds.height() - (cut?.safeInsetTop ?: 0) - (cut?.safeInsetBottom ?: 0)) / dp) }
        val p = android.graphics.Point(); @Suppress("DEPRECATION") windowManager.defaultDisplay.getRealSize(p); return android.util.SizeF(p.x / dp, p.y / dp) }
    /** Another size than the page was made for (a bar that stays, a window dragged smaller): the page is laid out again. */
    private fun refit() { val v = shown ?: return; val r = room(); if (kotlin.math.abs(r.width - v.room.width) > 1 || kotlin.math.abs(r.height - v.room.height) > 1) show(at, light = false) }
    /** A stick stepped to another key: it sounds like any other step. */
    internal fun moved() = feedback.move()
    /** A turn of the welcome is right. */
    internal fun learnt() = feedback.done()
    /** [heard]: the press that led here has made its sound already. */
    protected fun next(heard: Boolean = false) { if (at == pages.lastIndex) return done(); if (!heard) feedback.move(); show(at + 1) }
    protected fun back() { if (at == 0) return done(); feedback.back(); show(at - 1) }

    // ---- Buttons ------------------------------------------------------------------------------------------------
    private var lt = false; private var rt = false
    /** The triggers send how far they're pulled on most controllers: here they become presses like any other. */
    override fun onGenericMotionEvent(e: MotionEvent): Boolean { var taken = false; if (e.action == MotionEvent.ACTION_MOVE) {
            fun pull(a: Int, b: Int, was: Boolean, code: Int): Boolean { val v = maxOf(e.getAxisValue(a), e.getAxisValue(b)); val on = if (was) v > .3f else v > .5f; if (on != was) shown?.hero?.button(code, on); return on }
            rt = pull(MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS, rt, KeyEvent.KEYCODE_BUTTON_R2); lt = pull(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE, lt, KeyEvent.KEYCODE_BUTTON_L2)
            taken = shown?.hero?.sticks(e) == true }
        return taken || super.onGenericMotionEvent(e) }
    /** A press before any setup has been applied to it (the welcome learns from it). */
    protected open fun raw(e: KeyEvent): Boolean = false
    protected val remote get() = Controls.of(this, settings).remote
    protected open val skip get() = if (remote) "Hold Back to skip" else "Hold {START} to skip"
    private var held = false
    private val hold by lazy { HoldMark(window.decorView, Design.SETUP_LEAVE_HOLD_MS, { shown?.bar?.invalidate() }) { held = true; skipped() } }
    /** Held long enough: out, and it counts as seen. */
    protected open fun skipped() = done()
    /** Skipping: hold Start, or Back on a remote. A tap still does what it always does. */
    private fun skips(e: KeyEvent): Boolean { val c = e.keyCode; if (c != (if (remote) KeyEvent.KEYCODE_BACK else KeyEvent.KEYCODE_BUTTON_START)) return false
        if (e.action == KeyEvent.ACTION_DOWN) { if (e.repeatCount == 0) { held = false; hold.press() }; return true }
        if (!hold.down) return true; hold.letGo(); if (!held && !e.isCanceled && shown?.hero !is FacesHero) tap(if (remote) KeyEvent.KEYCODE_BUTTON_B else c); return true }
    private fun tap(code: Int) { val hero = shown?.hero; if (hero?.button(code, true) == true) { when (hero.sound(code)) { Hero.Sound.KEY -> feedback.key(); Hero.Sound.MOVE -> feedback.move(); else -> Unit }; hero.button(code, false) } else press(code) }
    override fun dispatchKeyEvent(e: KeyEvent): Boolean { if (skips(e) || raw(e)) return true
        val k = FaceButtons.event(e); val code = when (k.keyCode) { KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> KeyEvent.KEYCODE_BUTTON_A; KeyEvent.KEYCODE_BACK -> KeyEvent.KEYCODE_BUTTON_B; else -> k.keyCode }
        if (code != KeyEvent.KEYCODE_BUTTON_A && code != KeyEvent.KEYCODE_BUTTON_B && code !in PAD) return super.dispatchKeyEvent(e)
        if (k.action == KeyEvent.ACTION_UP) { shown?.hero?.button(code, false); return true }
        val hero = shown?.hero; if (hero?.button(code, true) == true) { when (hero.sound(code)) { Hero.Sound.KEY -> if (k.repeatCount == 0) feedback.key(); Hero.Sound.MOVE -> feedback.move(); else -> Unit }; return true }
        if (k.repeatCount == 0) press(code); return true }
    protected open fun press(code: Int) { when (code) { KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_RIGHT -> next(); KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_DPAD_LEFT -> back() } }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt(KEY, at) }
    override fun onStop() { hold.letGo(); shown?.hero?.stop(); super.onStop() }
    override fun onRestart() { super.onRestart(); shown?.hero?.start(!WhatsNew.motionAllowed()) }
    override fun onDestroy() { hold.letGo(); shown?.hero?.stop(); feedback.release(); super.onDestroy() }
    override fun onUserLeaveHint() { super.onUserLeaveHint(); if (leaveCloses) finishAndRemoveTask() }
    protected var leaveCloses = true
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) hideBars() else hold.letGo() }
    private fun fullScreen() { window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }; hideBars()
        root.setOnApplyWindowInsetsListener { v, i -> val cut = i.displayCutout; v.setPadding(cut?.safeInsetLeft ?: 0, cut?.safeInsetTop ?: 0, cut?.safeInsetRight ?: 0, cut?.safeInsetBottom ?: 0); i } }
    @Suppress("DEPRECATION") private fun hideBars() { if (Build.VERSION.SDK_INT >= 30) { window.setDecorFitsSystemWindows(false); window.insetsController?.let { it.hide(WindowInsets.Type.systemBars()); it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE } }
        else window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION }

    // ---- A finger (What's new) ------------------------------------------------------------------------------------
    // Beside the buttons, never instead of them: nothing here takes Android's focus, so a finger leaves nothing lit behind and the next press
    // goes where it always went. A swipe never closes the pages, and one from the screen's sides is Android's own.
    private var touchX = 0f; private var touchY = 0f; private var taps = false; private var swipes = false
    override fun dispatchTouchEvent(e: MotionEvent): Boolean { if (!whatsNew) return super.dispatchTouchEvent(e); val dp = resources.displayMetrics.density; val dx = e.x - touchX; val dy = e.y - touchY
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { touchX = e.x; touchY = e.y; taps = true; val (l, r) = sides(); swipes = e.x > l && e.x < root.width - r }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> { taps = false; swipes = false }
            MotionEvent.ACTION_MOVE -> { if (kotlin.math.hypot(dx, dy) > android.view.ViewConfiguration.get(this).scaledTouchSlop) taps = false
                if (swipes && kotlin.math.abs(dx) > SWIPE * dp && kotlin.math.abs(dx) > 1.5f * kotlin.math.abs(dy)) { swipes = false; if (dx < 0) { if (at < pages.lastIndex) next() } else if (at > 0) back() } }
            MotionEvent.ACTION_UP -> { if (taps) touched(e.x, e.y); taps = false; swipes = false } }
        return true }
    /** How wide Android's own back swipe is on either side, hidden bars or not. */
    private fun sides(): Pair<Float, Float> { val least = SIDE * resources.displayMetrics.density; val i = window.decorView.rootWindowInsets ?: return least to least
        val (l, r) = if (Build.VERSION.SDK_INT >= 30) i.getInsetsIgnoringVisibility(WindowInsets.Type.systemGestures()).let { it.left to it.right } else @Suppress("DEPRECATION") i.systemGestureInsets.let { it.left to it.right }
        return maxOf(least, l.toFloat()) to maxOf(least, r.toFloat()) }
    private fun touched(x: Float, y: Float) { val v = shown ?: return; val o = IntArray(2); fun inside(w: View): Boolean { w.getLocationInWindow(o); return x >= o[0] && y >= o[1] && x < o[0] + w.width && y < o[1] + w.height }
        val names = v.names
        if (inside(v.bar)) { val b = v.bar.hintAt(x - o[0])?.lastOrNull { it is HintPart.Badge && !it.held } as? HintPart.Badge ?: return; when (b.button) { ControllerButton.A -> tap(KeyEvent.KEYCODE_BUTTON_A); ControllerButton.B -> tap(KeyEvent.KEYCODE_BUTTON_B); ControllerButton.Y -> tap(KeyEvent.KEYCODE_BUTTON_Y); ControllerButton.R1 -> tap(KeyEvent.KEYCODE_BUTTON_R1); else -> Unit } }
        else if (names != null && inside(names)) { if (v.hero.pick(names.nameAt(x - o[0], y - o[1]))) feedback.move() }
        else if (inside(v.hero) && v.hero.touched(x - o[0], y - o[1])) feedback.move() }

    private companion object { const val KEY = "page"; const val LOOK = 350L; /** How far a finger goes for the next page, and how far from the sides it sets off at least (dp). */ const val SWIPE = 40f; const val SIDE = 32f
        val PAD = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
            KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT) }
}
