package com.example.gridime

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.exp
import kotlin.math.min

/**
 * Try your buttons: ten small lights that show you're on to something (1.4, Emre's 2B). Five pairs, the last one round,
 * because those two are buttons. They never say which button comes next.
 *  - They first show after [FIRST] right presses in a row at a human pace; after a slip, [AGAIN] bring them back for a while.
 *  - A slip puts them out from right to left; they stay faint a moment, then fade. So does a long pause.
 * Only their brightness ever changes, and they redraw only while it does.
 */
class FollowLights(context: Context) : View(context) {
    /** Where they go (in this view), worked out as they're drawn: the pictured screen, or the room under the words. */
    var place: () -> RectF? = { null }
    var accent = SettingsStyle.accent

    private var step = 0
    private var paced = 0                                  // right presses in a row, none rushed
    private var lastAt = 0L
    private var againUntil = 0L                            // until then a few right ones are enough
    private var up = false
    private val all = Glow()
    private val each = Array(KonamiCode.CODE.size) { Glow() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pause = Runnable { slip() }
    private val fade = Runnable { all.to(0f, Design.LIGHTS_OUT); postInvalidateOnAnimation() }

    /** A brightness on its way: critically damped, so it can't go past. */
    private class Glow {
        private var from = 0f; private var to = 0f; private var start = 0L; private var ms = 0L
        fun at(now: Long): Float { if (now >= start + ms) return to; if (now <= start) return from
            val x = 7.5f * (now - start) / ms; return to + (from - to) * (1f + x) * exp(-x) }
        fun to(v: Float, over: Long, after: Long = 0L) { val now = SystemClock.uptimeMillis(); if (v == to && now >= start) return
            from = at(now); to = v; start = now + after; ms = if (ValueAnimator.areAnimatorsEnabled()) over else 0L }
        fun moving(now: Long) = now < start + ms
    }

    /** After every press: how many are right so far ([KonamiCode.onStep]). */
    fun follow(right: Int) {
        val now = SystemClock.uptimeMillis()
        val slipped = right <= step
        if (slipped && step > 0) slip()
        paced = if (right == 0) 0 else if (slipped || now - lastAt < PACE_MS) 1 else paced + 1
        step = right; lastAt = now
        removeCallbacks(pause)
        if (right == 0) return
        if (!up && (paced >= FIRST || right >= AGAIN && now < againUntil)) { up = true; removeCallbacks(fade); all.to(1f, Design.LIGHTS_IN) }
        if (!up) return
        for (i in 0 until right) each[i].to(1f, Design.LIGHTS_ONE)
        if (right < each.size) postDelayed(pause, KonamiCode.MAX_GAP_MS)
        postInvalidateOnAnimation()
    }

    private fun slip() {
        if (up) {
            val lit = step
            for (i in 0 until lit) each[i].to(0f, Design.LIGHTS_ONE, after = (lit - 1 - i) * Design.LIGHTS_DRAIN)
            postDelayed(fade, Design.LIGHTS_LINGER)
            againUntil = SystemClock.uptimeMillis() + AGAIN_MS
        }
        up = false; step = 0; paced = 0
        postInvalidateOnAnimation()
    }

    /** The reward starts: they fade under it. */
    fun leave() { removeCallbacks(pause); up = false; step = 0; paced = 0; fade.run() }
    /** The test is over (or begins): gone, and nothing remembered. */
    fun clear() { removeCallbacks(pause); removeCallbacks(fade); up = false; step = 0; paced = 0; againUntil = 0L
        all.to(0f, 0L); each.forEach { it.to(0f, 0L) }; invalidate() }

    /** For the checks: how bright they are together, and each of them. */
    internal fun lightsForCheck(): Pair<Float, List<Float>> = SystemClock.uptimeMillis().let { now -> all.at(now) to each.map { it.at(now) } }
    internal fun movingForCheck() = SystemClock.uptimeMillis().let { now -> all.moving(now) || each.any { it.moving(now) } }
    internal var drawnForCheck: RectF? = null

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val strength = all.at(now)
        val room = if (strength > 0f) place() else null
        drawnForCheck = null
        if (room != null) {
            val r = min(Design.LIGHTS_DP * resources.displayMetrics.density, room.width() * Design.LIGHTS_WIDTH / UNITS)
            var x = room.centerX() - r * UNITS / 2f; val y = room.centerY()
            drawnForCheck = RectF(x, y - r, x + r * UNITS, y + r)
            for (i in each.indices) {
                val on = each[i].at(now)
                paint.color = Contrast.withAlpha(Contrast.over(Contrast.withAlpha(accent, (255 * on).toInt()), Design.INK_LIGHT),
                    (255 * strength * (Design.LIGHTS_REST + (1f - Design.LIGHTS_REST) * on)).toInt())
                val corner = if (i >= each.size - 2) r else r * 0.5f
                canvas.drawRoundRect(x, y - r, x + 2 * r, y + r, corner, corner, paint)
                x += 2 * r + if (i % 2 == 0) IN_PAIR * r else BETWEEN * r
            }
        }
        if (all.moving(now) || strength > 0f && each.any { it.moving(now) }) postInvalidateOnAnimation()
    }

    private companion object {
        const val FIRST = 6; const val AGAIN = 3; const val AGAIN_MS = 10_000L; const val PACE_MS = 120L
        // in halves of a light: ten of them, a small gap inside each pair and a wider one between pairs
        const val IN_PAIR = 1.8f; const val BETWEEN = 3f; const val UNITS = 41f
    }
}
