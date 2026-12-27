package com.example.gridime

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Turns "Hold {job:shift} and press {job:delete}" into words and button badges. A written-out {X} stays that button (Settings' own navigation). */
object HintText {
    /** {X} = a button, {SELECTx2} = press it twice quickly, {DUP}/{DDOWN}/{DLEFT}/{DRIGHT} = a D-pad direction. */
    private val token = Regex("""\{([A-Z0-9]+?)(?:x(\d))?\}""")

    fun parse(template: String): List<HintPart> {
        val text = JobHints.fill(template)          // {job:delete} is the button that deletes now (JobHints)
        val parts = mutableListOf<HintPart>()
        var last = 0
        token.findAll(text).forEach { match ->
            text.substring(last, match.range.first).trim().takeIf { it.isNotEmpty() }?.let { parts += HintPart.Text(it) }
            val name = match.groupValues[1]
            val button = ControllerButton.values().firstOrNull { it.name == name }
            val presses = match.groupValues[2].toIntOrNull() ?: 1
            val dpad = mapOf("DUP" to 'U', "DDOWN" to 'D', "DLEFT" to 'L', "DRIGHT" to 'R')[name]
            parts += when { button != null -> HintPart.Badge(button, presses); dpad != null -> HintPart.Dpad(dpad); else -> HintPart.Text(match.value) }
            last = match.range.last + 1
        }
        text.substring(last).trim().takeIf { it.isNotEmpty() }?.let { parts += HintPart.Text(it) }
        return markHolds(parts)
    }

    private val holdWord = Regex("""(?i)(^|\s)hold$""")

    /**
     * The one rule for held buttons, so every hint follows it: a button right after the word "hold"
     * is held (the word goes into its HOLD capsule), and so is the first button of a combo
     * ("{R2} + {A}": hold RT, press A).
     */
    private fun markHolds(parts: List<HintPart>): List<HintPart> {
        val out = parts.toMutableList()
        out.indices.forEach { i ->
            val badge = out[i] as? HintPart.Badge ?: return@forEach
            val before = out.getOrNull(i - 1) as? HintPart.Text
            val after = out.getOrNull(i + 1) as? HintPart.Text
            if (before != null && holdWord.containsMatchIn(before.text)) {
                out[i] = badge.copy(held = true)
                out[i - 1] = HintPart.Text(before.text.replace(holdWord, "").trim())
            } else if (after != null && after.text.startsWith("+") && out.getOrNull(i - 1) !is HintPart.Badge) {
                out[i] = badge.copy(held = true)
            }
        }
        return out.filterNot { it is HintPart.Text && it.text.isEmpty() }.flatMap(::remoteHolds)
    }

    private val holdRemoteKey = Regex("""(?i)\bhold (OK|Back)\b""")

    /** A remote has no badges, so "hold OK" becomes the same capsule with the key's name in it. */
    private fun remoteHolds(part: HintPart): List<HintPart> {
        if (part !is HintPart.Text) return listOf(part)
        val out = mutableListOf<HintPart>()
        var last = 0
        holdRemoteKey.findAll(part.text).forEach { m ->
            part.text.substring(last, m.range.first).trim().takeIf { it.isNotEmpty() }?.let { out += HintPart.Text(it) }
            out += HintPart.HeldWord(m.groupValues[1])
            last = m.range.last + 1
        }
        part.text.substring(last).trim().takeIf { it.isNotEmpty() }?.let { out += HintPart.Text(it) }
        return out
    }
}

/**
 * Small quiet label above a group of settings, in sentence case ("Get started"): plain words, no spaced-out
 * capitals (brand voice and design bible rule 15; capitals dropped everywhere, 30 Oct 2026).
 */
class SectionHeader(context: Context, title: String) : TextView(context) {
    init {
        val dp = resources.displayMetrics.density
        text = title
        textSize = Design.TYPE_SECTION
        typeface = SettingsStyle.medium
        setTextColor(SettingsStyle.textSecondary)
        // starts where the row titles start (card inset + row padding), so text lines up down the page
        setPadding(((Design.CARD_INSET + Design.SPACE_L) * dp).roundToInt(), (Design.SPACE_XXL * dp).roundToInt(), 0, (Design.SPACE_S * dp).roundToInt())
    }
}

/**
 * A page's own title, for a page that is about one thing in hand ("Buttons for AYN Odin 2"), with one quiet line of
 * gist under it. Starts where the row titles start, like the section labels.
 */
class PageHeader(context: Context, title: String, note: String = "") : LinearLayout(context) {
    private val name = TextView(context)
    private val line = TextView(context)

    init {
        val dp = resources.displayMetrics.density
        orientation = VERTICAL
        setPadding(((Design.CARD_INSET + Design.SPACE_L) * dp).roundToInt(), (Design.SPACE_L * dp).roundToInt(), ((Design.CARD_INSET + Design.SPACE_L) * dp).roundToInt(), 0)
        name.apply { text = title; textSize = Design.TYPE_TITLE; typeface = SettingsStyle.medium; setTextColor(SettingsStyle.textPrimary) }
        line.apply { text = note; textSize = Design.TYPE_CAPTION; setTextColor(SettingsStyle.textSecondary); setLineSpacing(0f, Design.LINE_CAPTION) }
        addView(name, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        if (note.isNotEmpty()) addView(line, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = (Design.SPACE_XS * dp).roundToInt() })
    }

    /** The title as drawn (checks read it). */
    val title: String get() = name.text.toString()
    fun rename(title: String) { name.text = title }
}

/** A rounded card that groups related rows, with hairlines between them. */
class SettingsCard(context: Context) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    private var rows = 0

    init {
        orientation = VERTICAL
        val pad = (Design.CARD_INSET * dp).roundToInt()
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            cornerRadius = Design.RADIUS_CARD * dp
            setColor(SettingsStyle.surface)
            setStroke(max(1, (Design.STROKE_HAIRLINE * dp).roundToInt()), Design.EDGE_CARD)
        }
    }

    fun addRow(row: View) {
        if (rows > 0) {
            addView(View(context).apply { setBackgroundColor(SettingsStyle.divider) },
                LayoutParams(LayoutParams.MATCH_PARENT, max(1, (Design.STROKE_HAIRLINE * dp).roundToInt())).apply {
                    marginStart = (Design.SPACE_L * dp).roundToInt()
                    marginEnd = (Design.SPACE_L * dp).roundToInt()
                })
        }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        rows++
    }
}

/**
 * Section tabs across the top, switched with the shoulder buttons.
 * Every tab is a pill; an indicator in the highlight colour slides to the one you're on.
 */
private const val TAB_MOTION_MS = Design.MOTION_CONTROL

class TabBar(
    context: Context,
    private val titles: List<String>,
    private val signs: List<Sign>,
    private val onTap: (Int) -> Unit
) : View(context) {

    /**
     * Without shoulder buttons (a TV remote), the tabs take the focus: up from the first row lands
     * here, left and right switch sections, down goes back to the list. With a remote there's also
     * a keyboard key at the end of the row ([onKeyboard]), since there's no Y.
     */
    var remote = false
        set(v) { field = v; invalidate() }
    var onKeyboard: () -> Unit = {}
    var onDown: () -> Unit = {}
    var onBack: () -> Unit = {}

    /**
     * One layer in: the tabs step aside for "‹ Buttons" (press it, or B) and the page's own name, and come back with you.
     * It stays there however far the page scrolls, and slides off the top while the keyboard is up. The tabs' slim line is the tabs'
     * own: one layer in there are none on screen, so nothing of them is drawn there (Emre, 27 Dec 2026).
     */
    private var step: Pair<String, String>? = null
    private var shownStep: Pair<String, String>? = null
    /** 0 = the tabs, 1 = the way back. */
    private var stepIn = 0f
    private var stepAnim: ValueAnimator? = null
    private val backRect = RectF()
    private val name = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = SettingsStyle.medium }
    /** What the bar says one layer in: where back leads and the page's name (for the checks: null while the tabs show). */
    internal val stepForCheck get() = step
    internal val backRectForCheck get() = backRect
    /** What the last frame drew: the tabs, the way back, never both. */
    internal val drawnForCheck = mutableListOf<String>()

    fun deeper(to: Pair<String, String>?) {
        if (to == step) return
        step = to; if (to != null) shownStep = to
        stepAnim?.cancel()
        val end = if (to != null) 1f else 0f
        if (!isLaidOut || stepIn == end) { stepIn = end; invalidate(); return }
        stepAnim = ValueAnimator.ofFloat(stepIn, end).apply {
            duration = Design.MOTION_PAGE; interpolator = Design.EASE_OUT
            addUpdateListener { stepIn = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    /** "‹ Buttons" in a pill like the tabs', then the page's name. Where there isn't room for both the name goes first. */
    private fun drawStep(canvas: Canvas, alpha: Float) {
        drawnForCheck += "step"
        val (back, page) = shownStep ?: return
        val layer = if (alpha < 1f) canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * alpha).roundToInt()) else -1
        val cy = height / 2f; val left = Design.SPACE_XL * dp + (1f - stepIn) * 12f * dp
        val end = width - Design.SPACE_L * dp - (if (remote) tabHeight * 1.3f else findWidth()) - Design.SPACE_M * dp
        val chevron = 6f * dp
        fun pill(word: Boolean) = if (word) tabPad * 2 + chevron + Design.SPACE_S * dp + text.measureText(back) else tabHeight * 1.2f
        name.textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, Design.TYPE_TITLE, resources.displayMetrics)
        fun room(word: Boolean) = end - left - pill(word) - Design.SPACE_M * dp
        val word = name.measureText(page) <= room(true)
        if (!word && name.measureText(page) > room(false)) name.textSize *= (room(false) / name.measureText(page)).coerceIn(0.7f, 1f)
        backRect.set(left, cy - tabHeight / 2f, left + pill(word), cy + tabHeight / 2f)
        fill.color = SettingsStyle.surface
        canvas.drawRoundRect(backRect, tabHeight / 2f, tabHeight / 2f, fill)
        val x = if (word) backRect.left + tabPad else backRect.centerX() - chevron / 2f
        Icons.line(ring, dp, SettingsStyle.textPrimary)
        canvas.drawLine(x + chevron, cy - chevron, x, cy, ring); canvas.drawLine(x, cy, x + chevron, cy + chevron, ring)
        if (word) {
            text.color = SettingsStyle.textPrimary; text.alpha = 255; text.textAlign = Paint.Align.LEFT
            canvas.drawText(back, x + chevron + Design.SPACE_S * dp, cy - (text.descent() + text.ascent()) / 2f, text)
            text.textAlign = Paint.Align.CENTER
        }
        name.color = SettingsStyle.textPrimary
        val fits = android.text.TextUtils.ellipsize(page, name, room(word).coerceAtLeast(0f), android.text.TextUtils.TruncateAt.END)
        canvas.drawText(fits, 0, fits.length, backRect.right + Design.SPACE_M * dp, cy - (name.descent() + name.ascent()) / 2f, name)
        if (hasFocus() && focusSlot < titles.size) {
            ring.color = SettingsStyle.accent; ring.strokeWidth = Design.STROKE_FOCUS * dp
            val g = ring.strokeWidth / 2f; val r = tabHeight / 2f - g
            canvas.drawRoundRect(backRect.left + g, backRect.top + g, backRect.right - g, backRect.bottom - g, r, r, ring)
        }
        if (layer >= 0) canvas.restoreToCount(layer)
    }
    /**
     * A controller: Find sits at the top right, "{START} Find", where people look for search (Emre, 5 Nov 2026).
     * It moved up from the bottom bar, which also lost "{L1} {R1} Sections" since the badges here say it.
     */
    var findKey = false
        set(v) { field = v; invalidate() }
    var onFind: () -> Unit = {}
    private val findRect = RectF()
    private fun findWidth() = if (!findKey || remote) 0f else tabPad * 0.6f * 2 + painter.width(ControllerButton.START) + Design.SPACE_S * dp + 16f * dp
    /** The slot the focus is on: a tab, or titles.size for the keyboard key. */
    private var focusSlot = 0
    private val keyRect = RectF()
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    init {
        isFocusable = true
        isFocusableInTouchMode = true      // reachable even after the screen was touched
        defaultFocusHighlightEnabled = false
    }

    override fun onFocusChanged(gained: Boolean, direction: Int, previous: android.graphics.Rect?) {
        super.onFocusChanged(gained, direction, previous)
        if (gained) focusSlot = selected
        invalidate()
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val last = if (remote) titles.size else titles.lastIndex
        // One layer in the bar holds the way back (and a remote's keyboard key), no tabs to step through
        if (step != null) when (keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { focusSlot = selected; invalidate(); return true }
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { if (remote) focusSlot = titles.size; invalidate(); return true }
            android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_BUTTON_A ->
                if (focusSlot < titles.size) { if (event.repeatCount == 0) onBack(); return true }
        }
        when (keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> if (focusSlot > 0) { focusSlot--; if (focusSlot < titles.size) onTap(focusSlot) }
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> if (focusSlot < last) { focusSlot++; if (focusSlot < titles.size) onTap(focusSlot) }
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> onDown()
            android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_BUTTON_A ->
                if (focusSlot == titles.size) onKeyboard() else onDown()
            android.view.KeyEvent.KEYCODE_DPAD_UP -> Unit
            else -> return super.onKeyDown(keyCode, event)
        }
        invalidate()
        return true
    }

    private val dp = resources.displayMetrics.density
    private val painter = BadgePainter(dp).apply { scale = 1.45f }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, Design.TYPE_CAPTION, resources.displayMetrics)
        typeface = SettingsStyle.medium
    }
    private val tabHeight = 36f * dp
    private val tabGap = Design.SPACE_S * dp
    private val tabPad = 16f * dp

    var style: ButtonStyle = ButtonStyle.XBOX
        set(value) {
            field = value
            painter.style = value
            invalidate()
        }

    var selected = 0
        private set
    /** Where the row of tabs has slid to, when they don't all fit. The highlight itself is on the chosen tab at once ([selected]). */
    private var indicator = 0f
    private var anim: ValueAnimator? = null

    /** Where the row stands (between tabs while it slides). */
    val indicatorAt: Float get() = indicator

    /**
     * 0 = the tabs as usual; 1 = folded into a slim line of bars at the bottom edge of this view, one per
     * tab and as wide as it, the one you're on in the highlight colour. Settings moves this with the
     * keyboard sliding up (and slides this view up so only that line shows): the tabs themselves shrink
     * into the line, so nothing appears from behind anything.
     */
    var collapse = 0f
        set(v) { val c = v.coerceIn(0f, 1f); if (field != c) { field = c; invalidate() } }
    /** How tall the folded line is (the part of this view still showing with the keyboard up). */
    val foldedHeightPx: Float get() = FOLDED_DP * dp
    private val tabRects = mutableListOf<RectF>()

    /**
     * A tab with something new waiting (the Konami Code's themes in Look): it widens a little and carries a small
     * spark in the highlight colour after its title until that section is opened. [markAlpha] grows it in.
     */
    var marks: Set<Int> = emptySet()
        set(v) { field = v; invalidate() }
    /** The tabs whose signs are growing in right now, together (the others with a sign show it fully). */
    var growing: Set<Int> = emptySet()
    /** One tab's sign (or none: -1), for the simple case. */
    var marked: Int
        get() = marks.firstOrNull() ?: -1
        set(v) { marks = if (v < 0) emptySet() else setOf(v); growing = marks }
    private fun room(i: Int) = if (i !in marks) 0f else if (i in growing) markAlpha else 1f
    private fun sign(i: Int) = if (i !in marks) 0f else if (i in growing) signAlpha else 1f
    /** How far the marked tab has widened (0..1). */
    var markAlpha = 1f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    /** How far the sign has appeared (0..1): it grows in from a point, with one soft ring opening around it. */
    var signAlpha = 1f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val signRoom get() = SIGN_ROOM_DP * dp
    private val signPaint = Paint()
    /** For the checks: what a tap on tab [index] does. */
    internal fun onTapForTest(index: Int) = onTap(index)

    fun select(index: Int) {
        // The focus ring follows the section, however it was switched (L1/R1 too)
        if (focusSlot < titles.size) focusSlot = index
        if (index == selected) return
        selected = index
        anim?.cancel()
        anim = ValueAnimator.ofFloat(indicator, index.toFloat()).apply {
            duration = TAB_MOTION_MS
            interpolator = Design.EASE_STANDARD
            addUpdateListener {
                indicator = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), (64f * dp).roundToInt())
    }

    /** Where the tabs may be drawn: between the badges (or the keyboard key) at the ends. */
    private var clipLeft = 0f
    private var clipRight = 0f

    private fun layoutTabs() {
        tabRects.clear()
        // A remote has no L1/R1 (no badges at the ends); it has the keyboard key at the end instead
        val left = if (remote) Design.SPACE_L * dp else Design.SPACE_L * dp + painter.width(ControllerButton.L1) + Design.SPACE_M * dp
        val right = if (remote) Design.SPACE_L * dp + tabHeight * 1.3f + Design.SPACE_S * dp
            else Design.SPACE_L * dp + painter.width(ControllerButton.R1) + Design.SPACE_M * dp +
                (if (findKey) findWidth() + Design.SPACE_L * dp else 0f)
        clipLeft = left; clipRight = width - right
        val available = width - left - right
        // With signs, a new-spark takes its tab's sign's place until the tab is visited, so it needs no room of its own
        fun measure(signs: Boolean) = titles.mapIndexed { i, it ->
            text.measureText(it) + if (signs) 2 * signPad + Design.SIGN_TAB_ROOM * dp else 2 * tabPad + signRoom * room(i) }
        // Signs only where every tab still fits with them: a tab you can't see helps nobody. (The Odin is 2 dp short of the full padding)
        signPad = Design.SIGN_TAB_PAD * dp
        val short = measure(true).sum() + tabGap * (titles.size - 1) - available
        if (short > 0f) signPad -= short / (2 * titles.size)
        signed = signPad >= Design.SIGN_TAB_PAD_MIN * dp
        val widths = measure(signed)
        val total = widths.sum() + tabGap * (titles.size - 1)
        // Centre the tabs; if they don't fit, they slide (with the indicator) so the chosen one stays in view
        fun startFor(i: Int): Float {
            val before = widths.take(i).sum() + tabGap * i
            return (left + available / 2f - (before + widths[i] / 2f)).coerceIn(left + available - total, left)
        }
        var x = if (total <= available) left + (available - total) / 2f else {
            val lo = floor(indicator).toInt().coerceIn(0, titles.lastIndex)
            val hi = ceil(indicator).toInt().coerceIn(0, titles.lastIndex)
            val t = indicator - floor(indicator)
            startFor(lo) + (startFor(hi) - startFor(lo)) * t
        }
        val top = (height - tabHeight) / 2f
        widths.forEach { w ->
            tabRects += RectF(x, top, x + w, top + tabHeight)
            x += w + tabGap
        }
    }

    private val fade = Paint()
    /** The tabs carry their signs right now (there is room for all of them). */
    internal var signed = false
        private set
    private var signPad = 0f
    private val tabSignPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** A tab's pill as drawn right now: itself, or on its way to (or as) its bar in the folded line. */
    private fun shaped(rect: RectF): RectF {
        if (collapse <= 0f) return rect
        val c = collapse
        val e = c * c * (3 - 2 * c)                                  // smooth, so it settles softly
        val h = tabHeight + (FOLD_BAR_DP * dp - tabHeight) * e
        val cy = rect.centerY() + (height - FOLDED_DP * dp / 2f - rect.centerY()) * c
        val inset = FOLD_INSET_DP * dp * e
        return RectF(rect.left + inset, cy - h / 2f, rect.right - inset, cy + h / 2f)
    }

    override fun onDraw(canvas: Canvas) {
        layoutTabs()
        val c = collapse
        // Words, badges and rings belong to the full tabs: they're gone in the first third of the fold
        val chrome = (1f - c / 0.35f).coerceIn(0f, 1f)
        // How far the tabs have stepped aside. One goes before the other comes, so their words never lie over each other
        drawnForCheck.clear()
        val gone = (2f * stepIn).coerceAtMost(1f); val come = (2f * stepIn - 1f).coerceAtLeast(0f) * chrome
        if (gone < 1f) drawTabs(canvas, c, chrome * (1f - stepIn), gone)
        if (come > 0f) drawStep(canvas, come)
        drawEnds(canvas, chrome)
    }

    private fun drawTabs(canvas: Canvas, c: Float, chrome: Float, aside: Float) {
        drawnForCheck += "tabs"
        val ringGap = 3.5f * dp + 2.5f * dp
        val layer = if (aside > 0f) canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * (1f - aside)).roundToInt()) else -1
        canvas.save()
        canvas.clipRect(clipLeft - ringGap, 0f, clipRight + ringGap, height.toFloat())
        fill.color = SettingsStyle.blend(SettingsStyle.surface, SettingsStyle.track, c)
        tabRects.forEach { val s = shaped(it); val rr = s.height() / 2f; canvas.drawRoundRect(s, rr, rr, fill) }

        // The highlight: on the chosen tab from the first frame, never on its way there (Emre, 26 Dec 2026: "still lingers on the previous tab")
        val a = shaped(tabRects[selected.coerceIn(0, tabRects.lastIndex)])
        val r = a.height() / 2f
        fill.color = SettingsStyle.accent
        canvas.drawRoundRect(a, r, r, fill)

        if (c > 0.35f) for (m in marks) if (m in tabRects.indices && sign(m) > 0f) {
            val bar = shaped(tabRects[m])
            fill.color = SettingsStyle.accent; fill.alpha = (255 * ((c - 0.35f) / 0.65f) * sign(m)).roundToInt()
            canvas.drawCircle(bar.right + 4f * dp, bar.centerY(), 2f * dp, fill); fill.alpha = 255
        }
        if (chrome > 0f) {
            val baseline = a.centerY() - (text.descent() + text.ascent()) / 2f
            text.alpha = 255
            titles.forEachIndexed { i, title ->
                val onIndicator = if (i == selected) 1f else 0f
                text.color = SettingsStyle.blend(SettingsStyle.textSecondary, SettingsStyle.onAccent, onIndicator)
                text.alpha = (255 * chrome).roundToInt()
                val shift = if (signed) -Design.SIGN_TAB_ROOM * dp / 2f else signRoom * room(i) / 2f
                // In the sign's place the sign leaves first, then the spark comes: never one over the other
                val signAlpha = if (signed) ((sign(i) - SIGN_LEAVES) / (1f - SIGN_LEAVES)).coerceAtLeast(0f) else sign(i); val markAlpha = room(i)
                canvas.drawText(title, tabRects[i].centerX() - shift, baseline, text)
                val signX = tabRects[i].left + signPad + Design.SIGN_TAB * dp; val still = (1f - sign(i) / SIGN_LEAVES).coerceAtLeast(0f)
                if (signed && still > 0f) signs[i].draw(canvas, signX, tabRects[i].centerY(), Design.SIGN_TAB * dp,
                    Icons.line(tabSignPaint, dp, text.color).apply { alpha = (still * chrome * (Design.ALPHA_SIGN + (255 - Design.ALPHA_SIGN) * onIndicator)).roundToInt() })
                if (markAlpha > 0f && signAlpha > 0f) {
                    // The sign: a small pixel spark after the title (white on the chosen tab). It grows in from a
                    // point (first half), while one thin ring opens around it and fades (the whole way)
                    val sx = if (signed) signX else tabRects[i].right - tabPad - signRoom * markAlpha / 2f + SIGN_GAP_DP * dp / 2f
                    val sy = if (signed) tabRects[i].centerY() else baseline - text.textSize * 0.36f
                    val colour = SettingsStyle.blend(SettingsStyle.accent, SettingsStyle.onAccent, onIndicator)
                    val grow = (signAlpha / 0.5f).coerceAtMost(1f); val g = 1f - (1f - grow) * (1f - grow)   // eases out
                    PixelSpark.draw(canvas, sx, sy, SIGN_PX_DP * dp * (0.35f + 0.65f * g), colour, g * chrome, signPaint)
                    if (signAlpha < 1f) {
                        val e = 1f - (1f - signAlpha) * (1f - signAlpha)
                        ringPaint.color = colour; ringPaint.strokeWidth = Design.STROKE_SIGN * dp
                        ringPaint.alpha = (150 * (1f - signAlpha) * chrome).roundToInt()
                        canvas.drawCircle(sx, sy, (4f + 12f * e) * dp, ringPaint)
                    }
                }
            }
            text.alpha = 255
        }

        // Focus (moving through the tabs without shoulder buttons): a ring round the tab. On the
        // chosen tab it rides with the fill, so the two always move as one
        if (c == 0f && hasFocus() && focusSlot < titles.size) {
            val f = if (focusSlot == selected) a else tabRects[focusSlot.coerceIn(0, tabRects.lastIndex)]
            // On the tab's own edge, never outside it, so it can't reach the next tab (design audit, 28 Oct 2026)
            // On the chosen (accent-filled) tab the ring is drawn in the text colour, a little inside the edge
            val onChosen = focusSlot == selected
            ring.color = if (onChosen) SettingsStyle.onAccent else SettingsStyle.accent
            ring.strokeWidth = Design.STROKE_FOCUS * dp
            val g = ring.strokeWidth / 2f + if (onChosen) 2f * dp else 0f
            canvas.drawRoundRect(f.left + g, f.top + g, f.right - g, f.bottom - g, r - g, r - g, ring)
        }
        canvas.restore()

        // Tabs that run past the ends fade out softly instead of being cut
        val first = tabRects.first(); val last = tabRects.last()
        val fw = 16f * dp
        val bg = SettingsStyle.background
        val clear = bg and 0x00FFFFFF
        if (first.left < clipLeft - 1f) {
            // The solid end overlaps the clip line by 2 px, so no seam shows where the tab is cut (audit, 28 Oct 2026)
            val x0 = clipLeft - ringGap - 2f * dp
            fade.shader = android.graphics.LinearGradient(x0 + 2f * dp, 0f, x0 + 2f * dp + fw, 0f, bg, clear, android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(x0, 0f, x0 + 2f * dp + fw, height.toFloat(), fade)
        }
        if (last.right > clipRight + 1f) {
            val x1 = clipRight + ringGap + 2f * dp
            fade.shader = android.graphics.LinearGradient(x1 - 2f * dp - fw, 0f, x1 - 2f * dp, 0f, clear, bg, android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(x1 - 2f * dp - fw, 0f, x1, height.toFloat(), fade)
        }
        // A new-spark on a tab that's out of view (small screens): it waits by the button that goes there
        if (chrome > 0f) for (m in marks) if (m in tabRects.indices && sign(m) > 0f) {
            val at = tabRects[m].right - tabPad
            val rb = width - Design.SPACE_L * dp - (if (findKey) findWidth() + Design.SPACE_L * dp else 0f); val lb = Design.SPACE_L * dp + painter.width(ControllerButton.L1)
            val x = if (at > clipRight) rb else if (at < clipLeft) lb else continue          // on the badge's own corner, clear of the tabs
            PixelSpark.draw(canvas, x, height / 2f - 11f * dp, SIGN_PX_DP * dp, SettingsStyle.accent, sign(m) * chrome * (1f - stepIn), signPaint)
        }
        if (layer >= 0) canvas.restoreToCount(layer)
    }

    /** What sits at the ends: the shoulder badges and Find, or a remote's keyboard key. */
    private fun drawEnds(canvas: Canvas, chrome: Float) {
        val cy = height / 2f
        if (chrome <= 0f) return
        val layer = if (chrome < 1f) canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * chrome).roundToInt()) else -1
        if (remote) {
            // The keyboard key: a small keyboard drawn in a round key
            val right = width - Design.SPACE_L * dp
            keyRect.set(right - tabHeight * 1.3f, tabRects[0].top, right, tabRects[0].bottom)
            fill.color = SettingsStyle.surface
            canvas.drawRoundRect(keyRect, tabHeight / 2f, tabHeight / 2f, fill)
            Icons.keyboard(canvas, keyRect.centerX(), cy, 8f * dp, Icons.line(ring, dp, SettingsStyle.textSecondary), fill)
        } else {
            // Shoulder button badges at each end of the tabs, and gone with them
            if (stepIn < 0.5f) {
                val shoulders = if (stepIn > 0f) canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * (1f - 2f * stepIn)).roundToInt()) else -1
                painter.draw(canvas, ControllerButton.L1, Design.SPACE_L * dp, cy)
                val fw = if (findKey) findWidth() + Design.SPACE_L * dp else 0f
                painter.draw(canvas, ControllerButton.R1, width - Design.SPACE_L * dp - fw - painter.width(ControllerButton.R1), cy)
                if (shoulders >= 0) canvas.restoreToCount(shoulders)
            }
            if (findKey) {
                // Find: a quiet pill like a tab, its button first, then a magnifier (the bar below says Find)
                val right = width - Design.SPACE_L * dp
                findRect.set(right - findWidth(), tabRects[0].top, right, tabRects[0].bottom)
                fill.color = SettingsStyle.surface
                canvas.drawRoundRect(findRect, tabHeight / 2f, tabHeight / 2f, fill)
                val bx = findRect.left + tabPad * 0.6f
                val end = painter.draw(canvas, ControllerButton.START, bx, cy)
                Icons.magnifier(canvas, end + Design.SPACE_S * dp + 7f * dp, cy, 5.5f * dp, Icons.line(ring, dp, SettingsStyle.textPrimary))
            }
        }
        // The keyboard key's own focus ring
        if (hasFocus() && focusSlot >= titles.size) {
            val f = keyRect
            ring.color = SettingsStyle.accent
            ring.strokeWidth = Design.STROKE_FOCUS * dp
            val g = ring.strokeWidth / 2f
            canvas.drawRoundRect(f.left + g, f.top + g, f.right - g, f.bottom - g, tabHeight / 2f - g, tabHeight / 2f - g, ring)
        }
        if (layer >= 0) canvas.restoreToCount(layer)
    }

    companion object {
        const val FOLDED_DP = 16f       // the folded line: what still shows of the tabs with the keyboard up
        const val FOLD_BAR_DP = 4f      // each bar's thickness when folded
        const val FOLD_INSET_DP = 8f    // each bar is this much shorter than its tab at both ends
        const val SIGN_ROOM_DP = 16f    // the marked tab grows this much: a gap and the spark
        const val SIGN_GAP_DP = 6f
        const val SIGN_LEAVES = 0.3f    // the share of a spark's growing-in in which the tab's sign fades out
        const val SIGN_PX_DP = 1.4f     // one pixel of the spark (7 x 7 of them)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP && findKey && !remote && findRect.contains(e.x, e.y)) { onFind(); return true }
        if (e.actionMasked == MotionEvent.ACTION_UP && step != null) { if (collapse < 0.5f && backRect.contains(e.x, e.y)) onBack(); return true }
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            tabRects.indexOfFirst { it.contains(e.x, e.y) }.takeIf { it >= 0 }?.let { onTap(it) }
        }
        return true
    }
}

/**
 * A button held to do something (1.4): the clock of its fill, and of what happens at the end, so full is exactly the moment it happens.
 * It shows in the very first frame ([FIRST]), and let go early it runs back from where it was. Pressed again on the way back it goes on from there.
 */
class HoldMark(private val host: View, private val ms: Long, private val changed: () -> Unit, private val done: () -> Unit) {
    private var from = 0f; private var at = 0L
    var down = false; private set
    private val full = Runnable { done() }
    private val now get() = android.os.SystemClock.uptimeMillis()
    fun press() { from = max(level(), FIRST); at = now; down = true; host.removeCallbacks(full); host.postDelayed(full, ms); changed() }
    fun letGo() { if (!down) return; from = level(); at = now; down = false; host.removeCallbacks(full); changed() }
    /** 0 nothing, 1 it happens. */
    fun level(): Float { val t = (now - at).toFloat(); return if (down) (from + (1 - from) * t / ms).coerceAtMost(1f) else (from - t / Design.MOTION_HOLD_BACK).coerceAtLeast(0f) }
    val moves get() = level().let { if (down) it < 1f else it > 0f }
    companion object { /** The rounded end of the capsule: enough to see that it's heard. */ const val FIRST = .14f }
}

/** The control guide along the bottom, like a console: [A] Select  [B] Close ... */
class ControlBar(context: Context) : View(context) {

    private val dp = resources.displayMetrics.density
    private val painter = BadgePainter(dp).apply { scale = Design.BADGE_INLINE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, Design.TYPE_CAPTION, resources.displayMetrics)
        typeface = SettingsStyle.medium
        color = SettingsStyle.textSecondary
    }
    /** The words' colour: lighter where the bar stands on Inlay's light. */
    var ink: Int get() = text.color; set(v) { text.color = v; invalidate() }
    /** The hold this bar shows: its HOLD fills. Where no hint names it, [holdLine] comes up in the hints' place once it's more than a tap. */
    var hold: HoldMark? = null
    var holdLine: String? = null
    private var groups: List<List<HintPart>> = emptyList()
    private var shortLast: List<HintPart>? = null
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * The tour's page dots, at the start of the bar ([count] pages, [current] lit), on small screens where a
     * row of their own would take the keyboard's room. The buttons then sit at the bar's end.
     */
    var dots: Pair<Int, Int>? = null
        set(v) { field = v; invalidate() }

    /** [short]: the last hint in fewer words, for where the whole line has no room. */
    fun show(style: ButtonStyle, hints: List<String>, short: String? = null) {
        painter.style = style
        groups = hints.map { HintText.parse(it) }
        shortLast = short?.let { HintText.parse(it) }
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), (44f * dp).roundToInt())
    }

    private val hairline = Paint().apply { color = Design.EDGE_DIVIDER }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), max(1f, Design.STROKE_HAIRLINE * dp), hairline)
        val held = hold?.level() ?: 0f; painter.hold = held; if (hold?.moves == true) postInvalidateOnAnimation()
        // one leaves before the other comes: never two lines on top of each other
        val other = holdLine?.takeIf { held > TAP && groups.none { g -> g.any { it is HintPart.HeldWord || it is HintPart.Badge && it.held } } }?.let { ((held - TAP) / (.3f)).coerceAtMost(1f) } ?: 0f
        if (other > 0f) { val out = other < .5f; val s = canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * kotlin.math.abs(1 - 2 * other)).roundToInt())
            if (out) hints(canvas) else HintText.parse(holdLine!!).let { painter.drawLine(canvas, it, (width - painter.measureLine(it, text)) / 2f, height / 2f, text) }
            canvas.restoreToCount(s) } else hints(canvas)
    }

    private val spots = ArrayList<Pair<Float, List<HintPart>>>()
    /** The hint at [x], for a finger. */
    fun hintAt(x: Float): List<HintPart>? { val near = SPOT * dp; return spots.firstOrNull { (l, parts) -> x >= l - near && x <= l + painter.measureLine(parts, text) + near }?.second }

    private fun hints(canvas: Canvas) {
        spots.clear()
        // On narrow screens: first tighten the gaps, then leave out the least needed hints
        // (the one just before "Close" goes first; "Close" always stays).
        var shown = groups
        var gap = Design.SPACE_XL * dp
        fun total() = shown.sumOf { painter.measureLine(it, text).toDouble() }.toFloat() + gap * (shown.size - 1)
        val dotsW = dots?.let { (n, _) -> (n - 1) * (8f + Design.SPACE_XS) * dp + (24f + Design.SPACE_XL) * dp } ?: 0f
        val room = width - 2 * Design.SPACE_L * dp - dotsW
        if (total() > room) gap = Design.SPACE_L * dp
        shortLast?.let { if (total() > room) shown = shown.dropLast(1) + listOf(it) }
        while (shown.size > 1 && total() > room) shown = shown.filterIndexed { i, _ -> i != shown.size - 2 }
        val d = dots
        var x = (width - total()) / 2f
        if (d != null) {
            // Dots at the start, the same dots as the tour's own row: 8 dp, the current one a 24 dp pill
            val h = 8f * dp; var dx = Design.SPACE_L * dp; val cy = height / 2f
            for (i in 0 until d.first) {
                val w = if (i == d.second) 24f * dp else h
                dotPaint.color = if (i == d.second) SettingsStyle.accent else Design.DOT_IDLE
                canvas.drawRoundRect(dx, cy - h / 2, dx + w, cy + h / 2, h / 2, h / 2, dotPaint)
                dx += w + Design.SPACE_XS * dp
            }
            x = width - Design.SPACE_L * dp - total()
        }
        shown.forEach { parts ->
            spots += x to parts
            painter.drawLine(canvas, parts, x, height / 2f, text)
            x += painter.measureLine(parts, text) + gap
        }
    }
    private companion object { /** Held this far it's no tap any more. */ const val TAP = .27f; /** A finger may miss by this much (dp). */ const val SPOT = 7f }
}


