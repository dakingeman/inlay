package com.example.gridime

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The colour maths behind the tour's light, in OKLCH (a colour space where "lightness" and "colour
 * strength" mean what they look like, so every hue comes out equally soft). Works for any colour:
 * the presets and anything the colour slider makes.
 */
object AccentLight {
    private fun lin(c: Int): Double { val v = c / 255.0; return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }
    private fun gam(v: Double): Int { val c = if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1 / 2.4) - 0.055; return (c.coerceIn(0.0, 1.0) * 255).roundToInt() }

    /** Lightness (0–1), chroma (colour strength) and hue (degrees) of a colour. */
    fun oklch(color: Int): DoubleArray {
        val r = lin(Color.red(color)); val g = lin(Color.green(color)); val b = lin(Color.blue(color))
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        val L = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
        val A = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
        val B = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
        val h = Math.toDegrees(atan2(B, A)).let { if (it < 0) it + 360 else it }
        return doubleArrayOf(L, hypot(A, B), h)
    }

    /** Back to an ordinary colour. Out-of-range colours are brought in by lowering the chroma, never by clipping the hue. */
    fun color(L: Double, C: Double, h: Double, alpha: Int = 255): Int {
        var c = C
        repeat(12) {
            val a = c * cos(Math.toRadians(h)); val b = c * sin(Math.toRadians(h))
            val l = (L + 0.3963377774 * a + 0.2158037573 * b).pow(3)
            val m = (L - 0.1055613458 * a - 0.0638541728 * b).pow(3)
            val s = (L - 0.0894841775 * a - 1.2914855480 * b).pow(3)
            val r = 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
            val g = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
            val bl = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
            if (r in -0.001..1.001 && g in -0.001..1.001 && bl in -0.001..1.001 || c < 0.002) return Color.argb(alpha, gam(r), gam(g), gam(bl))
            c *= 0.85
        }
        return Color.argb(alpha, gam(L), gam(L), gam(L))
    }

    /** True when the colour exists on an ordinary (sRGB) screen. */
    private fun inGamut(L: Double, C: Double, h: Double): Boolean {
        val a = C * cos(Math.toRadians(h)); val b = C * sin(Math.toRadians(h))
        val l = (L + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val m = (L - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val s = (L - 0.0894841775 * a - 1.2914855480 * b).pow(3)
        val r = 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
        val g = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
        val bl = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
        return r in -0.0005..1.0005 && g in -0.0005..1.0005 && bl in -0.0005..1.0005
    }

    /** The most vivid a colour of this lightness and hue can be on a screen. */
    fun maxChroma(L: Double, h: Double): Double {
        var lo = 0.0; var hi = 0.4
        repeat(24) { val mid = (lo + hi) / 2; if (inGamut(L, mid, h)) lo = mid else hi = mid }
        return lo
    }
}

/**
 * Inlay's light, locked by Emre on 26 December 2026 (the project's LOCKED-light recipe; changing it needs his yes): three folds
 * of light that wander once round in 24 seconds. Every point is ONE number, how much light, 0 to 1; a fixed ramp in OKLCH turns
 * it into a colour. So no highlight, ready-made or your own, can make it brighter, muddier or stronger than that.
 * Lengths are in heights of the page, from its middle. InlayLightTest holds it to the recipe's own numbers.
 */
internal class InlayLight(accent: Int) {
    private val near: Double; private val turn: Double; private val strength: Double
    init { val (_, c, h) = AccentLight.oklch(accent).toList(); fun d(x: Double) = ((h - x + 540) % 360) - 180
        // towards blue from both sides, from yellow towards orange: nothing ever turns through green
        val lean = (if (d(118.0) > 0 && d(264.0) < 0) 1.0 else -.6) * min(abs(d(118.0)) / 24, abs(d(264.0)) / 40).coerceIn(0.0, 1.0)
        near = h + lean * NEAR; turn = lean * (FAR - NEAR); strength = min(1.0, c / .085) * (1 - .46 * exp(-(d(108.0) / 30).pow(2))) }
    /** The two colour parts of the ramp, by how much light there is. */
    private val rampA = FloatArray(RAMP + 1); private val rampB = FloatArray(RAMP + 1)
    init { for (i in 0..RAMP) { val y = i / RAMP.toDouble(); val g = C0 * (1 - y); val c = C1 * strength * y; val h = Math.toRadians(near + turn * (1 - y)); rampA[i] = (g * .17 + c * cos(h)).toFloat(); rampB[i] = (-g * .985 + c * sin(h)).toFloat() } }

    /** The colour at a point, as three parts of light (linear), into [out]. [v]: how much of a corner it is ([corner]). */
    private fun colour(y: Float, py: Float, v: Float, out: FloatArray) {
        val l0 = min(L0 + (L1 - L0) * y - .030f * v * (1 - y * .6f) - .012f * (py + .5f) * (1 - y), L1); val i = (y * RAMP + .5f).toInt(); val a = rampA[i]; val b = rampB[i]
        var l = l0 + .3963377774f * a + .2158037573f * b; var m = l0 - .1055613458f * a - .0638541728f * b; var s = l0 - .0894841775f * a - 1.291485548f * b; l *= l * l; m *= m * m; s *= s * s
        out[0] = 4.0767416621f * l - 3.3077115913f * m + .2309699292f * s; out[1] = -1.2684380046f * l + 2.6097574011f * m - .3413193965f * s; out[2] = -.0041960863f * l - .7034186147f * m + 1.707614701f * s
    }

    /** A picture of it, [w] by [h] points, 16 bits a colour, for a page [wide] heights wide. [quiet]: how much of the light is left at a point; [corners]: see [corner]. */
    fun paint(into: ShortArray, w: Int, h: Int, wide: Float, seconds: Double, quiet: FloatArray?, corners: FloatArray) {
        val f = Folds(seconds); val xs = FloatArray(w) { ((it + .5f) / w - .5f) * wide }; val bend = FloatArray(w) { f.bendY(xs[it]) }; val rgb = FloatArray(3); var o = 0
        for (j in 0 until h) { val py = (j + .5f) / h - .5f; val bx = f.bendX(py)
            for (i in 0 until w) { val px = xs[i]; val y = f.light(px + bx, py + bend[i]) * (quiet?.get(j * w + i) ?: 1f)
                colour(y, py, corners[j * w + i], rgb); for (k in 0..2) into[o++] = SHADES[(rgb[k] * SHADE_STEPS).toInt().coerceIn(0, SHADES.size - 1)]; into[o++] = ONE } }
    }
    /** For the check: the light at a point and its colour in shades (0 to 255), before the grain. */
    internal fun at(px: Float, py: Float, seconds: Double): FloatArray { val f = Folds(seconds); val y = f.light(px + f.bendX(py), py + f.bendY(px)); val c = FloatArray(3); colour(y, py, corner(px, py), c)
        return floatArrayOf(y) + FloatArray(3) { (gamma(c[it].toDouble()) * 255).toFloat() } }
    /** The brightest it can ever be anywhere, with [more] shades of grain on top. */
    fun most(more: Float): Int { val c = FloatArray(3); colour(1f, 0f, 0f, c); val (r, g, b) = c.map { kotlin.math.ceil(gamma(it.toDouble()) * 255 + more).toInt() }; return Color.argb(255, r, g, b) }

    /** Where the three folds are at one moment. */
    private class Folds(seconds: Double) {
        private val u = seconds / ROUND % 1.0
        // the clock runs a little unevenly, so the light goes evenly
        private val a = 2 * Math.PI * (u + EVEN.withIndex().sumOf { (i, e) -> e[0] * cos(2 * Math.PI * (i + 1) * u) + e[1] * sin(2 * Math.PI * (i + 1) * u) })
        fun bendX(py: Float) = (.13 * sin(py * 2.3 + a + .6) + .055 * sin(py * 4.2 - a * 2 + 2.2)).toFloat()
        fun bendY(px: Float) = (.13 * sin(px * 1.6 - a * 2 + 1.9) + .055 * sin(px * 3.1 + a * 3 + .4)).toFloat()
        private val one = Fold(.50 + .26 * cos(a) + .10 * cos(3 * a + 1), .20 + .15 * sin(a + .7) + .06 * sin(2 * a), -.46 + .13 * sin(a + .4), .335f, .54f, 1.22f)
        private val two = Fold(-(.62 + .20 * cos(a * 2 + 1.7)), -.32 + .12 * sin(a - 1.1), -.30 + .20 * cos(a * 2), .50f, .32f, .80f)
        private val three = Fold(.55 * sin(a + 2.4), .55 + .05 * sin(3 * a), .12 * sin(a * 2 + .9), .34f, .34f, 1.15f)
        private val twoIs = (.50 * (.80 + .20 * sin(a * 2 + .3))).toFloat()
        fun light(qx: Float, qy: Float) = 1 - (1 - .92f * one.at(qx, qy)) * (1 - twoIs * two.at(qx, qy)) * (1 - .30f * three.at(qx, qy))
    }
    /** Light along a bent sheet: soft on one side, a little firmer on the other. */
    private class Fold(x: Double, y: Double, r: Double, private val near: Float, private val far: Float, long: Float) {
        private val x = x.toFloat(); private val y = y.toFloat(); private val c = cos(r).toFloat(); private val s = sin(r).toFloat(); private val ll = 1 / (long * long)
        fun at(px: Float, py: Float): Float { val dx = px - x; val dy = py - y; val across = -dx * s + dy * c; val along = dx * c + dy * s; val q = across * across; val w = near + (far - near) * (.5f + .5f * across / sqrt(q + .05f)); return fade(q / (w * w) + along * along * ll) }
    }
    companion object { /** Once round, in seconds; and the moment that stands for all of it where nothing moves. */ const val ROUND = 24.0; const val STILL = 10.0
        private const val L0 = .188f; private const val L1 = .345f; private const val C0 = .008; private const val C1 = .058; private const val NEAR = 14.0; private const val FAR = 38.0; private const val RAMP = 256
        private val EVEN = arrayOf(doubleArrayOf(.00243, .03493), doubleArrayOf(-.01175, .01182), doubleArrayOf(.00665, -.00224), doubleArrayOf(.00624, .00072), doubleArrayOf(-.00029, -.00089), doubleArrayOf(-.00226, .00048))
        /** exp(-q), looked up: three of them for every point of every picture. */
        private fun fade(q: Float): Float { val i = (q * FADE_STEPS).toInt(); return if (i < FADES.size) FADES[i] else 0f }
        private const val FADE_STEPS = 256f; private val FADES = FloatArray(12 * 256) { exp(-(it + .5f) / FADE_STEPS) }
        /** The corners are a little darker. */
        fun corner(px: Float, py: Float): Float { val d = px * px * .3844f + py * py; return 1 - exp(-d * d * 2.2f) }
        private fun gamma(v: Double) = if (v <= .0031308) v.coerceAtLeast(0.0) * 12.92 else 1.055 * v.pow(1 / 2.4) - .055
        private const val SHADE_STEPS = 16384f; private val ONE = android.util.Half.toHalf(1f)
        /** From light to the screen's own numbers, in 16 bits; the grain only ever adds, so its middle comes off here. The light never gets past a fifth of white. */
        private val SHADES by lazy { ShortArray(3277) { android.util.Half.toHalf((gamma((it + .5) / SHADE_STEPS) - Design.BACKDROP_GRAIN / 2.0 / 255).toFloat()) } }
    }
}

/**
 * The background of the welcome and of What's new: [InlayLight] in your colour, on graphite (never flat black), with the
 * light behind the words calmed. No tiles, no glow: everything else sits on top unchanged.
 *
 * The light is painted into a small picture (about 160 by 90 points, 15 a second: the recipe's lighter way, under a shade from the full one) and stretched over
 * the page, so what moves on top costs nothing extra. It keeps the shades between two screen colours (16 bits a channel), and
 * the grain goes on in the same stroke. Grain laid over it afterwards comes too late: the light has been rounded to whole
 * shades by then, and on a dark OLED you see where one ends (Emre, 26 Dec 2026: "I still see some banding").
 */
class Backdrop(private val accent: Int) : Drawable() {
    /** Whether it wanders, by the clock: every page goes on where the last one was. */
    var wanders = false
    private val blit = Paint(Paint.FILTER_BITMAP_FLAG); private val place = android.graphics.Matrix()
    private var hardware = false
    private fun step() = if (wanders) SystemClock.uptimeMillis() / Design.STAGE_DRIFT_STEP else HELD

    override fun draw(canvas: Canvas) {
        val b = bounds; if (b.width() <= 0 || b.height() <= 0) return
        hardware = canvas.isHardwareAccelerated; val s = step(); val now = shown?.takeIf { it.fits(accent, b.width(), b.height()) && (it.step == s || hardware && s != HELD && it.step != HELD && s - it.step in 0..LATE) } ?: Picture(accent, b.width(), b.height(), s, if (hardware && wanders) FIRST else POINTS).also { shown = it }
        place.setScale(b.width() / now.w.toFloat(), b.height() / now.h.toFloat()); place.postTranslate(b.left.toFloat(), b.top.toFloat()); now.light.setLocalMatrix(place)
        blit.shader = android.graphics.ComposeShader(now.light, GRAIN, android.graphics.PorterDuff.Mode.ADD); canvas.drawRect(b, blit)
    }
    /** The next moment of it, painted beside everything else; [ready] when it can be shown. */
    fun onward(ready: () -> Unit) { val w = bounds.width(); val h = bounds.height(); if (!hardware || w <= 0 || h <= 0) return ready()
        val s = step(); PAINTER.execute { val p = Picture(accent, w, h, s); MAIN.post { shown = p; ready() } } }

    /** One moment of the light, for a page of this size. */
    private class Picture(val accent: Int, val wide: Int, val high: Int, val step: Long, points: Float = POINTS) {
        private val small = sqrt(wide * high / points); val w = (wide / small).roundToInt().coerceAtLeast(8); val h = (high / small).roundToInt().coerceAtLeast(8)
        private val calmed = calms
        fun fits(a: Int, w: Int, h: Int) = calmed == calms && a == accent && w == wide && h == high
        val light: android.graphics.BitmapShader
        init { val across = maxOf(wide / high.toFloat(), NARROW); val k = "$w $h $across $calms"; val dots = ShortArray(w * h * 4)
            val q = calm.takeIf { it.first == k } ?: Triple(k, quiet(w, h, across), FloatArray(w * h) { InlayLight.corner(((it % w + .5f) / w - .5f) * across, (it / w + .5f) / h - .5f) }).also { calm = it }
            (lit.takeIf { it.first == accent } ?: (accent to InlayLight(accent)).also { lit = it }).second.paint(dots, w, h, across, if (step == HELD) InlayLight.STILL else step * Design.STAGE_DRIFT_STEP / 1000.0, q.second, q.third)
            // (a new picture each time: the screen may still be drawing the last one)
            val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.RGBA_F16); b.copyPixelsFromBuffer(java.nio.ShortBuffer.wrap(dots)); light = android.graphics.BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
    }

    companion object {
        private const val POINTS = 160f * 90; /** The very first one, while a page opens: the full one comes a moment later, from beside. */ private const val FIRST = 64f * 36; private const val HELD = -1L; /** This many steps behind is still good to show, while the next is painted. */ private const val LATE = 8
        private var shown: Picture? = null; @Volatile private var calm = Triple("", FloatArray(0), FloatArray(0)); @Volatile private var lit: Pair<Int, InlayLight> = 0 to InlayLight(0)
        private val PAINTER by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "light").apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 } } }
        private val MAIN by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
        /** An upright page gets the light of one a little wider than tall, drawn together: its own slice of it would be the dim middle. */
        private const val NARROW = 1.2f
        /**
         * How much of the light is left at each point: calm behind the words, which stand on the left (above, on an upright page).
         * One place for every page, so the light doesn't jump when you go on. Words read at the brightest point without it too (TourContrastTest).
         */
        private fun quiet(w: Int, h: Int, across: Float) = FloatArray(w * h) { val x = (it % w + .5f) / w - .5f; val y = (it / w + .5f) / h - .5f
            val a = if (across > NARROW) (x + .27f) / .30f else x / .62f; val b = if (across > NARROW) (y + .04f) / .62f else (y + .30f) / .30f; if (!calms) 1f else 1 - CALM * exp(-(a * a + b * b).pow(1.6f)) }
        private const val CALM = .85f; /** Off for the check that measures the words on the light at its brightest. */ @Volatile internal var calms = true

        /** Grain of its own for red, green and blue (or the tint would still show its steps), 0 to [Design.BACKDROP_GRAIN] shades. */
        private val GRAIN by lazy { val n = 128; val one = android.util.Half.toHalf(1f); var x = 7
            // (a plain way to draw lots: this runs while the first page opens)
            fun lot(): Int { x = x * 1664525 + 1013904223; return x ushr 24 }
            val shades = ShortArray(511) { android.util.Half.toHalf(it / 510f * Design.BACKDROP_GRAIN / 255) }; val dots = ShortArray(n * n * 4) { if (it % 4 == 3) one else shades[lot() + lot()] }
            val b = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.RGBA_F16); b.copyPixelsFromBuffer(java.nio.ShortBuffer.wrap(dots)); android.graphics.BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }

        /**
         * Grain: white at 0 to [most] shades, random per pixel (a fixed seed, so it's the same every time) and never whole
         * shades only. Added to a light in the same stroke ([android.graphics.ComposeShader]) it decides pixel by pixel which
         * way a shade in between is rounded: no edge is left to see. Never enough to see as noise.
         */
        fun grain(most: Int): Shader { val n = 128
            val fine = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.RGBA_F16).apply { density = noise.density }; Canvas(fine).drawBitmap(noise, 0f, 0f, Paint().apply { alpha = most })
            return android.graphics.BitmapShader(fine, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
        private val noise: android.graphics.Bitmap by lazy {
            val n = 128; val rnd = java.util.Random(7)
            android.graphics.Bitmap.createBitmap(IntArray(n * n) { val a = (rnd.nextInt(256) + rnd.nextInt(256)) / 2; (a shl 24) or 0xFFFFFF }, n, n, android.graphics.Bitmap.Config.ARGB_8888)
        }

        /** The brightest the light ever gets, anywhere and at any moment, with its brightest speck of grain: what words and marks are measured against. */
        fun peak(accent: Int): Int = InlayLight(accent).most(Design.BACKDROP_GRAIN / 2f)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}
