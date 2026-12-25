package com.example.gridime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import kotlin.math.roundToInt

/**
 * The three ways to type (1.4): one keyboard, two halves, or two halves with a stick each. One choice for the player,
 * stored as the two settings it always was (Split and Two-stick typing), so old backups still load.
 * The cards in Settings and the quick switch while typing both ask here what can be used, so they never disagree.
 */
enum class WayToType(val label: String) {
    NORMAL("Normal"), SPLIT("Split"), TWO_STICKS("Two sticks");

    fun on(s: KeyboardSettings) = s.copy(split = this != NORMAL, twoStick = this == TWO_STICKS)

    /** Why this way can't be used here right now, and the row that would change that (null: nothing here can). Null when it can. */
    fun blocked(context: Context, s: KeyboardSettings, controller: String?): Pair<String, String?>? {
        if (this == NORMAL) return null
        val c = Controls.of(context, s)
        if (this == TWO_STICKS) when {
            c.remote -> return "Needs a controller with two sticks" to null
            !c.sticks -> return "Turn on My handheld has sticks first" to "My handheld has sticks"
            s.twoStickLacks(controller) != null -> return s.twoStickLacks(controller)!! to null
        }
        return when {
            s.tvMode == TvMode.ON -> "Not in TV mode" to "TV mode"
            SplitRoom.splitPossible(context, s.language) -> null
            context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE -> "Needs a wide screen held sideways" to null
            // wide enough for a narrower language: this one's halves are what doesn't fit
            SplitRoom.splitPossible(context, Language.ENGLISH) -> "Not with ${s.language.label}" to "Language"
            else -> "This screen is too narrow for two halves" to null
        }
    }

    companion object {
        /** The way the keyboard types here: the one picked or, where that can't be, the nearest one that can. */
        fun now(context: Context, s: KeyboardSettings, controller: String?): WayToType {
            val picked = if (!s.split) NORMAL else if (s.twoStick) TWO_STICKS else SPLIT
            return values().take(picked.ordinal + 1).last { it.blocked(context, s, controller) == null }
        }

        fun usable(context: Context, s: KeyboardSettings, controller: String?) = values().filter { it.blocked(context, s, controller) == null }

        /** The way the quick switch goes to from here: the next one that can be used, round again (this one, when it's the only one). */
        fun next(context: Context, s: KeyboardSettings, controller: String?): WayToType =
            usable(context, s, controller).let { it[(it.indexOf(now(context, s, controller)) + 1) % it.size] }
    }
}

/** The three ways as small signs: one block, two blocks, two blocks with a dot in each. Solid, in one colour. */
object WaySign {
    const val WIDTH = 24f

    /** Centred on [cx], [cy]; [u] is one dp. */
    fun draw(c: Canvas, cx: Float, cy: Float, u: Float, way: WayToType, paint: Paint) {
        if (way == WayToType.NORMAL) return c.drawRoundRect(cx - 12 * u, cy - 7 * u, cx + 12 * u, cy + 7 * u, 4 * u, 4 * u, paint)
        val path = Path().apply { fillType = Path.FillType.EVEN_ODD }
        for (side in listOf(-1f, 1f)) {
            val x = cx + side * 6.6f * u
            path.addRoundRect(RectF(x - 5.4f * u, cy - 7 * u, x + 5.4f * u, cy + 7 * u), 3.6f * u, 3.6f * u, Path.Direction.CW)
            if (way == WayToType.TWO_STICKS) path.addCircle(x, cy, 2.7f * u, Path.Direction.CW)
        }
        c.drawPath(path, paint)
    }
}

/** The quick switch's pill: the three ways side by side, the one in use filled. It only shows; nothing in it can be pressed. */
class WayPill(context: Context) : View(context) {
    init { SettingsStyle.init(context) }          // the keyboard runs apart from Settings: its word font may not be loaded yet
    private val dp = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = Design.TYPE_CAPTION * resources.displayMetrics.scaledDensity; typeface = SettingsStyle.medium }
    private val parts = WayToType.values().map { (WaySign.WIDTH + SIGN_GAP + 2 * PART_PAD) * dp + word.measureText(it.label) }
    private val full = parts.sum() + 2 * EDGE * dp
    /** Narrow screens: everything a little smaller, so all three always fit. */
    private val fit = minOf(1f, (resources.displayMetrics.widthPixels - 2 * Design.SPACE_M * dp) / full)

    var way = WayToType.NORMAL
        private set
    private var usable = WayToType.values().toList()
    private var accent = Design.BRAND_ACCENT

    /** One word instead of the ways: the language just switched to, where no space bar can say it (Fewer keys). */
    var name: String? = null
        private set
    /** Hold Enter to send, where the page has no Enter key: the same icon and fill, and the word Send. */
    private var hold: EnterHold? = null

    fun show(way: WayToType, usable: List<WayToType>, accent: Int) {
        this.way = way; this.usable = usable; this.accent = accent; name = null; hold = null
        contentDescription = way.label
        invalidate()
    }
    fun show(name: String) { this.name = name; hold = null; contentDescription = name; invalidate() }
    fun show(hold: EnterHold, accent: Int) { show("Send"); this.hold = hold; this.accent = accent }
    private val sign get() = if (hold != null) (ENTER_SIZE * 2 + SIGN_GAP) * dp else 0f
    private val wide get() = name?.let { word.measureText(it) + sign + 2 * (PART_PAD + EDGE) * dp } ?: full

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((wide * fit).roundToInt(), (HEIGHT * dp * fit).roundToInt())

    override fun onDraw(canvas: Canvas) {
        canvas.scale(fit, fit)
        val full = wide
        val h = HEIGHT * dp; val edge = Design.STROKE_HAIRLINE * dp
        fill.style = Paint.Style.FILL; fill.color = Design.SURFACE_CARD
        canvas.drawRoundRect(0f, 0f, full, h, h / 2, h / 2, fill)
        fill.style = Paint.Style.STROKE; fill.strokeWidth = edge; fill.color = Design.EDGE_CARD
        canvas.drawRoundRect(edge / 2, edge / 2, full - edge / 2, h - edge / 2, h / 2, h / 2, fill)
        fill.style = Paint.Style.FILL
        name?.let {
            word.color = Design.TEXT_PRIMARY
            hold?.let { h -> drawHold(canvas, h, full, h0 = HEIGHT * dp) }
            return canvas.drawText(it, (PART_PAD + EDGE) * dp + sign, h / 2 - (word.ascent() + word.descent()) / 2, word)
        }
        var x = EDGE * dp
        for (w in WayToType.values()) {
            val wide = parts[w.ordinal]; val on = w == way
            if (on) { fill.color = accent; canvas.drawRoundRect(x, EDGE * dp, x + wide, h - EDGE * dp, h / 2, h / 2, fill) }
            val ink = if (on) Contrast.inkFor(accent) else if (w in usable) Design.TEXT_SECONDARY else Contrast.withAlpha(Design.TEXT_SECONDARY, Design.ALPHA_INACTIVE)
            fill.color = ink; word.color = ink
            WaySign.draw(canvas, x + (PART_PAD + WaySign.WIDTH / 2) * dp, h / 2, dp, w, fill)
            canvas.drawText(w.label, x + (PART_PAD + WaySign.WIDTH + SIGN_GAP) * dp, h / 2 - (word.ascent() + word.descent()) / 2, word)
            x += wide
        }
    }

    private fun drawHold(canvas: Canvas, hold: EnterHold, w: Float, h0: Float) {
        val m = hold.mark()
        if (m == null) { if (!hold.held) { alpha = 0f; return } }          // over: nothing left to show (the window goes by itself)
        else {
            if (!hold.held) alpha = m.strength.coerceAtLeast(m.send)
            fill.color = EnterHold.fill(Design.SURFACE_CARD, accent, Design.TEXT_PRIMARY)
            canvas.save(); canvas.clipRect(0f, 0f, w * m.fill, h0); canvas.drawRoundRect(0f, 0f, w, h0, h0 / 2, h0 / 2, fill); canvas.restore()
            val cx = (PART_PAD + EDGE + ENTER_SIZE) * dp
            fill.style = Paint.Style.STROKE; fill.strokeWidth = Design.STROKE_ICON * dp; fill.strokeCap = Paint.Cap.ROUND; fill.strokeJoin = Paint.Join.ROUND
            fun icon(look: EnterLook, a: Float) { if (a > 0f) { fill.color = Contrast.withAlpha(Design.TEXT_PRIMARY, (255 * a).roundToInt()); Icons.enter(canvas, cx, h0 / 2, ENTER_SIZE * 0.85f * dp, fill, look) } }
            icon(EnterLook.NEW_LINE, m.line); icon(EnterLook.SEND, m.send)
            fill.style = Paint.Style.FILL
        }
        postInvalidateOnAnimation()
    }

    private companion object { const val ENTER_SIZE = 8f; const val HEIGHT = 44f; const val EDGE = 5f; const val PART_PAD = 14f; const val SIGN_GAP = 8f }
}

/**
 * Shows the pill just above the keyboard for a moment. A window of its own that takes no touches and no focus, so
 * the keyboard never moves, resizes or waits for it. Made on the first switch, not before.
 */
class WayPillWindow(private val keyboard: View) {
    private val pill = WayPill(keyboard.context)
    private val popup = PopupWindow(pill, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        isTouchable = false; isFocusable = false; isClippingEnabled = false; animationStyle = 0
    }
    private val hide = Runnable { pill.animate().alpha(0f).setDuration(Design.MOTION_FADE).withEndAction { dismiss() }.start() }
    // The keyboard's height can change with the switch: the pill stays just above it
    private val follow = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> keyboard.post { if (popup.isShowing) popup.update(0, top(), -1, -1) } }

    fun show(way: WayToType, usable: List<WayToType>, accent: Int) = show { pill.show(way, usable, accent) }
    fun show(name: String) = show { pill.show(name) }
    fun show(hold: EnterHold, accent: Int) = show(EnterHold.HOLD_MS + EnterHold.SENT_MS) { pill.show(hold, accent) }
    internal fun nameForCheck() = pill.name

    private fun show(stay: Long = Design.PILL_STAY_MS, what: () -> Unit) {
        val was = pill.name; what()
        if (pill.name != was) dismiss()                  // another size: a new window
        pill.animate().cancel(); pill.alpha = 1f
        keyboard.removeCallbacks(hide)
        keyboard.postDelayed(hide, stay)
        if (popup.isShowing || keyboard.windowToken == null) return
        pill.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        // The keyboard may be closing at this very moment; then there is nothing to show it on
        runCatching { popup.showAtLocation(keyboard, Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, top()) }
        keyboard.addOnLayoutChangeListener(follow)
    }

    fun dismiss() {
        keyboard.removeCallbacks(hide); pill.animate().cancel()
        keyboard.removeOnLayoutChangeListener(follow)
        if (popup.isShowing) runCatching { popup.dismiss() }
    }

    /** Just above the keyboard, or over its first row where the keyboard fills the screen. */
    private fun top(): Int {
        val dp = keyboard.resources.displayMetrics.density
        val inWindow = IntArray(2).also { keyboard.getLocationInWindow(it) }[1]
        val onScreen = IntArray(2).also { keyboard.getLocationOnScreen(it) }[1]
        val gap = (Design.SPACE_M * dp).roundToInt()
        return maxOf(inWindow - pill.measuredHeight - gap, inWindow - onScreen + gap)
    }
}
