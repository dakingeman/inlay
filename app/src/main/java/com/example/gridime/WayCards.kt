package com.example.gridime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import kotlin.math.roundToInt

/**
 * "How you type" (1.4): the three ways as picture cards. Left and right choose, and it applies at once.
 * A way that can't be used here keeps its place, goes quiet, and [note] says why; A then goes to what would free it ([onUnlock]).
 */
@SuppressLint("ViewConstructor")
class WayCardsRow(
    context: Context,
    note: String?,
    chosen: WayToType,
    private val usable: List<WayToType>,
    fewerKeys: Boolean,
    private val onUnlock: (() -> Unit)?,
    private val onChange: (WayToType) -> Unit
) : SettingRow(context, TITLE, note, stacked = true) {

    var chosen = chosen
        private set
    /** Fewer keys is on: the pictured keyboard gets lower, like the real one. */
    var fewerKeys = fewerKeys
        set(v) { field = v; cards.invalidate() }
    private val cards = Cards(context)

    init {
        setControl(cards)
        cards.layoutParams = (cards.layoutParams as LayoutParams).apply { width = ViewGroup.LayoutParams.MATCH_PARENT }
        say()
    }

    private fun say() { cards.contentDescription = "${chosen.label}, chosen" }

    private fun choose(way: WayToType) {
        if (way == chosen || way !in usable) return
        chosen = way; say(); cards.invalidate()
        sounds?.key()
        onChange(way)
    }

    override fun step(dir: Int): Boolean {
        usable.getOrNull(usable.indexOf(chosen) + dir)?.let(::choose)
        return true
    }

    override fun activate() {
        if (onUnlock != null) { sounds?.confirm(); onUnlock.invoke() }
        else choose(usable[(usable.indexOf(chosen) + 1) % usable.size])
    }

    /** For the checks: where each card is and whether its name fits in it. */
    internal fun cardsForCheck() = cards.boxes().map { it to (cards.nameWidth(WayToType.values()[cards.boxes().indexOf(it)]) < it.width()) }

    private inner class Cards(context: Context) : View(context) {
        private val d = resources.displayMetrics.density
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val name = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = Design.TYPE_ROW * resources.displayMetrics.scaledDensity; typeface = SettingsStyle.medium; textAlign = Paint.Align.CENTER }
        private val low = resources.configuration.screenHeightDp < SHORT_SCREEN_DP

        fun nameWidth(way: WayToType) = name.measureText(way.label)

        override fun onMeasure(w: Int, h: Int) =
            setMeasuredDimension(MeasureSpec.getSize(w), ((if (low) CARD_LOW else CARD) * d).roundToInt())

        fun boxes(): List<RectF> {
            val w = (width - 2 * GAP * d) / 3f
            return List(3) { i -> (i * (w + GAP * d)).let { x -> RectF(x, 0f, x + w, height.toFloat()) } }
        }

        override fun onDraw(c: Canvas) = boxes().forEachIndexed { i, b ->
            val way = WayToType.values()[i]
            val on = way == chosen; val can = way in usable
            val r = RADIUS * d
            p.style = Paint.Style.FILL
            p.color = if (on) Design.SURFACE_RAISED else Design.WAY_CARD
            c.drawRoundRect(b, r, r, p)
            if (on) { p.color = SettingsStyle.accent; p.alpha = Design.ALPHA_TINT_TAG; c.drawRoundRect(b, r, r, p) }
            p.style = Paint.Style.STROKE
            p.strokeWidth = (if (on) Design.STROKE_FOCUS else Design.STROKE_HAIRLINE) * d
            p.color = if (on) SettingsStyle.accent else Design.EDGE_CARD
            c.drawRoundRect(RectF(b).apply { inset(p.strokeWidth / 2, p.strokeWidth / 2) }, r, r, p)
            p.style = Paint.Style.FILL
            // The name stands near the bottom; the picture takes the room over it, as large as fits
            val base = b.bottom - (if (low) 11f else 15f) * d
            val room = base + name.ascent() - b.top
            val u = minOf(1.28f * d, (b.width() - 22 * d) / 124f, (room - 14 * d) / 60f)
            picture(c, b.centerX(), b.top + room / 2 + 2 * d, u, way, on, can)
            name.color = if (on) SettingsStyle.textPrimary else SettingsStyle.textSecondary
            name.alpha = if (can) 255 else Design.ALPHA_INK_SOFT
            c.drawText(way.label, b.centerX(), base, name)
        }

        /** A small handheld in at most three tones: the screen, the keys as solid blocks, and only the sticks you type with lit. */
        private fun picture(c: Canvas, cx: Float, cy: Float, u: Float, way: WayToType, on: Boolean, can: Boolean) {
            fun box(l: Float, t: Float, w: Float, h: Float, r: Float, colour: Int) {
                p.color = colour
                c.drawRoundRect(cx + l * u, cy + t * u, cx + (l + w) * u, cy + (t + h) * u, r * u, r * u, p)
            }
            box(-60f, -30f, 120f, 60f, 22f, if (on) Design.WAY_BODY_ON else Design.WAY_BODY)
            box(-37f, -23f, 74f, 46f, 6f, Design.WAY_SCREEN)
            val keys = if (on) Design.WAY_KEYS_ON else if (can) Design.WAY_KEYS else Design.WAY_STICK
            val h = if (fewerKeys) 14f else 21f
            if (way == WayToType.NORMAL) box(-34f, 20 - h, 68f, h, 3.4f, keys)
            else { box(-34f, 20 - h, 27f, h, 3.4f, keys); box(7f, 20 - h, 27f, h, 3.4f, keys) }
            for (side in listOf(-1f, 1f)) {
                val lit = can && (side < 0 || way == WayToType.TWO_STICKS)
                p.color = if (lit) SettingsStyle.accent else if (on) Design.WAY_STICK_ON else Design.WAY_STICK
                if (lit && !on) p.alpha = Design.ALPHA_WAY_LIT
                c.drawCircle(cx + side * 48.5f * u, cy - 5 * u, 7.6f * u, p)
            }
        }

        @SuppressLint("ClickableViewAccessibility")          // the row itself is the control a screen reader uses
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP) boxes().indexOfFirst { it.contains(e.x, e.y) }.let { if (it >= 0) choose(WayToType.values()[it]) }
            return true
        }
    }

    companion object {
        const val TITLE = "How you type"
        const val SHORT_SCREEN_DP = 400
        private const val CARD = 146f
        private const val CARD_LOW = 100f
        private const val GAP = 12f
        private const val RADIUS = 14f
    }
}
