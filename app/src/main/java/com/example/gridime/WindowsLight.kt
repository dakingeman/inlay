package com.example.gridime

import android.os.SystemClock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * The light of Inlay for Windows (the LOCKED-light recipe's shape 1, version 2): daylight through a window with four leaning
 * panes, once round in the same 24 seconds. [InlayLight] turns it into colour; only its shape is here, and when it's there.
 *
 * It comes and goes by the clock ([come], [go]), pane after pane, in one picture with Inlay's own light: never two pictures
 * over each other, so the fine grain stays whole and nothing bands on the way.
 */
internal class WindowsLight(seconds: Double) {
    private val a = 2 * PI * (seconds / InlayLight.ROUND % 1.0)
    private val sway = .030 * sin(a + 1.6); private val ox = -.30 + .115 * cos(a); private val oy = .04 + .080 * sin(a); private val calm = (.92 + .04 * sin(a + 1)).toFloat()
    /** How much light there is at a point, 0 to 1. [d]: how far each pane is lit. */
    fun light(px: Float, py: Float, d: Day): Float { val x0 = ox - px; val y0 = py - oy; val x = ((x0 * .93 + y0 * (.40 + sway)) / .50).toFloat(); val y = ((y0 - x0 * (.10 + sway * .6)) / .50).toFloat()
        val far = .5f + .5f * sin(1.2f * (y + .25f * x).coerceIn(-1.3f, 1.3f)); val w = .088f + .080f * far          // the edges get softer the further the light falls
        val hx = rise(x / .07f); val hy = rise(y / .07f); val top = d.a + (d.b - d.a) * hx; val low = d.c + (d.d - d.c) * hx
        val panes = bars(x, w) * bars(y, w) * (top + (low - top) * hy) * calm * (1 - .36f * far); return 1 - (1 - panes) * (1 - .20f * fade((x * x + y * y) / 3)) }
    private fun bars(x: Float, w: Float) = rise((x + 1.13f) / w) * (1 - .90f * fade(x * x / (w * w * 3))) * rise((1.13f - x) / w)

    /** How much of it there is: all of it ([all]), and pane by pane. */
    data class Day(val all: Float, val a: Float, val b: Float, val c: Float, val d: Float)
    companion object {
        /** The whole change, the panes one after the other in it, and the way back. */ const val COME = 690L; private const val WHOLE = 600f; private const val PANE = 550f; private const val GO = 380f
        /** In colour: lighter by this much where it's brightest, that much stronger, and never nearer to Inlay's own hue than that. */ const val LIFT = .038f; const val STRONG = 1.22; const val LEAN = .9
        private val FULL = Day(1f, 1f, 1f, 1f, 1f)
        private var here = false; private var since = 0L; private var left: Day? = null
        /** It comes, from the moment [at] on; [now]: it's simply there. */
        fun come(at: Long, now: Boolean = false) { here = true; since = if (now) at - COME else at; left = null }
        /** It goes, from wherever it had got to. */
        fun go() { if (!here) return; val t = SystemClock.uptimeMillis(); left = day(t); here = false; since = t }
        /** How much of it there is at [t]; null: none, the light is Inlay's own. */
        fun day(t: Long): Day? { val x = (t - since).toFloat()
            if (!here) { val l = left ?: return null; val f = soft(x / GO); if (f >= 1f) { left = null; return null }; return l.copy(all = l.all * (1 - f)) }
            if (x < 0) return null; if (x >= COME) return FULL
            fun pane(late: Float) = land((x - late) / PANE)
            return Day(soft(x / WHOLE), pane(0f), pane(70f), pane(70f), pane(140f)) }
        /** It is changing right now: the next picture of it is wanted at once. */
        fun changes(t: Long) = if (here) t - since in 0..COME else left != null
        private fun soft(v: Float): Float { val x = v.coerceIn(0f, 1f); return x * x * (3 - 2 * x) }
        private fun land(v: Float): Float { val x = 1 - v.coerceIn(0f, 1f); return 1 - x * x * x }

        /** exp(-q), and the soft step 1 / (1 + exp(-x)), looked up: a dozen of them for every point. */
        private fun fade(q: Float): Float { val i = (q * 256).toInt(); return if (i < FADES.size) FADES[i] else 0f }
        private val FADES = FloatArray(12 * 256) { exp(-(it + .5f) / 256) }
        private fun rise(x: Float): Float { val i = ((x + REACH) * 128).toInt(); return if (i < 0) 0f else if (i < RISES.size) RISES[i] else 1f }
        private const val REACH = 14f; private val RISES = FloatArray((2 * REACH * 128).toInt()) { 1 / (1 + exp(-((it + .5f) / 128 - REACH))) }
    }
}
