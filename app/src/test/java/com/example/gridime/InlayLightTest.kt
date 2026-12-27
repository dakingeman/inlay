package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Inlay's light is the one Emre chose: measured against the recipe's own numbers (LOCKED-light, version 2, 27 Dec 2026). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class InlayLightTest {
    @org.junit.Before fun inlaysOwnLight() = noWindowsLight()
    /** Version 1, for the switch: second, x, y; how much light; red, green, blue in shades, before the grain. For the highlight #72D6E8. */
    private val locked = listOf(
        floatArrayOf(0f, -0.6f, -0.3f, 0.33606f, 21.54f, 31.48f, 41.34f),
        floatArrayOf(0f, 0f, 0f, 0.24653f, 20.77f, 27.69f, 36.08f),
        floatArrayOf(0f, 0.5f, 0.25f, 0.91258f, 16.51f, 58.56f, 74.6f),
        floatArrayOf(7f, -0.6f, -0.3f, 0.24907f, 20.78f, 27.79f, 36.22f),
        floatArrayOf(7f, 0f, 0f, 0.27605f, 21.07f, 28.95f, 37.83f),
        floatArrayOf(7f, 0.5f, 0.25f, 0.92437f, 16.11f, 59.17f, 75.27f),
        floatArrayOf(16f, -0.6f, -0.3f, 0.33289f, 21.52f, 31.35f, 41.16f),
        floatArrayOf(16f, 0f, 0f, 0.3445f, 21.65f, 31.9f, 41.9f),
        floatArrayOf(16f, 0.5f, 0.25f, 0.77836f, 19.72f, 51.69f, 66.9f))

    /**
     * Version 2's own numbers, for the highlight #72D6E8: second, x, y; with an oval round (0, 0), .62 by .28; with bands of .12 and .167;
     * then how much light, how much of it is left, how much darker the ground is; and red, green, blue in shades, before the grain.
     */
    private val recipe = """
        0 -0.6 -0.3 0 0 0.33606 1.0 0.0 19.35 28.26 38.02
        0 -0.6 -0.3 0 1 0.33606 0.98829 0.00025 19.23 27.98 37.66
        0 -0.6 -0.3 1 0 0.33606 0.97167 0.00315 18.48 27.0 36.54
        0 -0.6 -0.3 1 1 0.33606 0.97167 0.00315 18.48 27.0 36.54
        0 0 0 0 0 0.24653 1.0 0.0 17.74 23.55 31.49
        0 0 0 0 1 0.24653 1.0 0.0 17.74 23.55 31.49
        0 0 0 1 0 0.24653 0.2775 0.022 9.69 11.07 15.59
        0 0 0 1 1 0.24653 0.2775 0.022 9.69 11.07 15.59
        0 0.5 0.25 0 0 0.91258 1.0 0.0 16.71 68.57 88.05
        0 0.5 0.25 0 1 0.91258 0.97064 0.00063 17.65 66.12 85.33
        0 0.5 0.25 1 0 0.91258 0.88143 0.00656 18.3 57.85 76.04
        0 0.5 0.25 1 1 0.91258 0.88143 0.00656 18.3 57.85 76.04
        0 0.4 0.45 0 0 0.83528 1.0 0.0 18.95 61.59 80.23
        0 0.4 0.45 0 1 0.83528 0.5117 0.01053 16.79 29.44 40.87
        0 0.4 0.45 1 0 0.83528 0.99781 0.00097 18.69 61.18 79.79
        0 0.4 0.45 1 1 0.83528 0.5117 0.01053 16.79 29.44 40.87
        7 -0.6 -0.3 0 0 0.24907 1.0 0.0 17.8 23.69 31.68
        7 -0.6 -0.3 0 1 0.24907 0.98829 0.00025 17.69 23.48 31.42
        7 -0.6 -0.3 1 0 0.24907 0.97167 0.00315 16.97 22.62 30.44
        7 -0.6 -0.3 1 1 0.24907 0.97167 0.00315 16.97 22.62 30.44
        7 0 0 0 0 0.27605 1.0 0.0 18.3 25.06 33.59
        7 0 0 0 1 0.27605 1.0 0.0 18.3 25.06 33.59
        7 0 0 1 0 0.27605 0.2775 0.022 9.83 11.36 16.0
        7 0 0 1 1 0.27605 0.2775 0.022 9.83 11.36 16.0
        7 0.5 0.25 0 0 0.92437 1.0 0.0 16.12 69.58 89.16
        7 0.5 0.25 0 1 0.92437 0.97064 0.00063 17.18 67.09 86.41
        7 0.5 0.25 1 0 0.92437 0.88143 0.00656 18.05 58.68 77.01
        7 0.5 0.25 1 1 0.92437 0.88143 0.00656 18.05 58.68 77.01
        7 0.4 0.45 0 0 0.86487 1.0 0.0 18.07 64.07 83.06
        7 0.4 0.45 0 1 0.86487 0.5117 0.01053 17.0 30.37 42.12
        7 0.4 0.45 1 0 0.86487 0.99781 0.00097 17.81 63.65 82.6
        7 0.4 0.45 1 1 0.86487 0.5117 0.01053 17.0 30.37 42.12
        16 -0.6 -0.3 0 0 0.33289 1.0 0.0 19.3 28.08 37.78
        16 -0.6 -0.3 0 1 0.33289 0.98829 0.00025 19.18 27.81 37.43
        16 -0.6 -0.3 1 0 0.33289 0.97167 0.00315 18.43 26.84 36.31
        16 -0.6 -0.3 1 1 0.33289 0.97167 0.00315 18.43 26.84 36.31
        16 0 0 0 0 0.3445 1.0 0.0 19.52 28.75 38.69
        16 0 0 0 1 0.3445 1.0 0.0 19.52 28.75 38.69
        16 0 0 1 0 0.3445 0.2775 0.022 10.16 12.05 17.0
        16 0 0 1 1 0.3445 0.2775 0.022 10.16 12.05 17.0
        16 0.5 0.25 0 0 0.77836 1.0 0.0 20.74 57.49 75.41
        16 0.5 0.25 0 1 0.77836 0.97064 0.00063 20.91 55.53 73.11
        16 0.5 0.25 1 0 0.77836 0.88143 0.00656 19.96 48.72 65.14
        16 0.5 0.25 1 1 0.77836 0.88143 0.00656 19.96 48.72 65.14
        16 0.4 0.45 0 0 0.66212 1.0 0.0 21.08 47.95 64.01
        16 0.4 0.45 0 1 0.66212 0.5117 0.01053 15.38 24.24 33.86
        16 0.4 0.45 1 0 0.66212 0.99781 0.00097 20.83 47.6 63.62
        16 0.4 0.45 1 1 0.66212 0.5117 0.01053 15.38 24.24 33.86""".trimIndent().lines().map { l -> l.trim().split(" ").map { it.toFloat() } }

    @Test fun itIsTheRecipesLight() { val l = InlayLight(Design.BRAND_ACCENT); if (InlayLight.VERSION == 1) { for (v in locked) { val at = l.at(v[1], v[2], v[0].toDouble()); assertEquals("light at ${v.toList()}", v[3], at[0], .01f); for (i in 0..2) assertEquals("colour $i at ${v.toList()}", v[4 + i], at[1 + i], 1f) }; return }
        val c = FloatArray(2); val wide = 1920f / 1080
        for (v in recipe) { val oval = if (v[3] == 1f) listOf(android.graphics.RectF(.5f - .62f / 1.25f / wide, .5f - .28f / 1.25f, .5f + .62f / 1.25f / wide, .5f + .28f / 1.25f)) else emptyList(); Calm(oval, v[4] * .12f, v[4] * .167f).at(v[1] / wide + .5f, v[2] + .5f, c)
            assertEquals("left at $v", v[6], c[0], .002f); assertEquals("ground at $v", v[7], c[1], .0003f); val at = l.at(v[1], v[2], v[0].toDouble(), c[0], c[1]); assertEquals("light at $v", v[5], at[0], .01f); for (i in 0..2) assertEquals("colour $i at $v", v[8 + i], at[1 + i], 1f) } }

    /** From one page to the next the calm goes over softly, and arrives. */
    @Test fun theCalmGoesOver() { val a = Calmed.of(Calm(emptyList(), 0f, 0f), 40, 22); val b = Calmed.of(Calm.ALL, 40, 22); var at = a; var most = 0f; var n = 0
        while (at !== b && n++ < 40) { val next = at.towards(b, .22f); most = maxOf(most, (0 until 880).maxOf { kotlin.math.abs(next.left[it] - at.left[it]) }); at = next }; assertTrue("$n steps", at === b && n in 6..30); assertTrue("no jump: $most", most < .2f) }

    /** The small picture is made large without a step: from row to row and column to column the light never moves by a shade (the Odin, lab 32: up to 4 shades every 12 rows). */
    @Test fun noStepsWhenItIsMadeLarge() { for (way in listOf(false, true)) { Backdrop.enlarges = way; val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        for (second in listOf(3, 10, 17)) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis((second * 1000L - android.os.SystemClock.uptimeMillis()).mod(24_000L))); Backdrop(Design.BRAND_ACCENT).apply { wanders = true; calm = Calm(emptyList(), .1f, .16f); setBounds(0, 0, 1920, 1080) }.draw(Canvas(b))
            val px = IntArray(1920 * 1080); b.getPixels(px, 0, 1920, 0, 0, 1920, 1080); var most = 0f; var where = ""
            fun mean(x: Int, y: Int, down: Boolean): Float { var s = 0; for (k in 0 until 240) s += Color.blue(if (down) px[(y + k) * 1920 + x] else px[y * 1920 + x + k]); return s / 240f }
            for (x in 0..1680 step 240) { var was = mean(x, 0, false); for (y in 1 until 1080) { val m = mean(x, y, false); if (kotlin.math.abs(m - was) > most) { most = kotlin.math.abs(m - was); where = "row $y at $x" }; was = m } }
            for (y in 0..720 step 240) { var was = mean(0, y, true); for (x in 1 until 1920) { val m = mean(x, y, true); if (kotlin.math.abs(m - was) > most) { most = kotlin.math.abs(m - was); where = "column $x at $y" }; was = m } }
            println("steps, enlarged first $way, second $second: $most, $where"); assertTrue("enlarged first $way, second $second: $most shades, $where", most < 1f) } }
        Backdrop.enlarges = android.os.Build.VERSION.SDK_INT < 33 }

    @Test fun theLastPictureIsTheFirst() { val l = InlayLight(Design.BRAND_ACCENT); for (x in listOf(-.8f, 0f, .5f)) assertEquals(l.at(x, .1f, 0.0)[0], l.at(x, .1f, 23.9999)[0], .001f) }

    /** On the screen, away from the calm behind the words: the recipe's colours, and the grain neither brightens nor tints them. */
    @Test fun thePageShowsIt() { val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888); Backdrop(Design.BRAND_ACCENT).apply { calm = Calm(emptyList(), 0f, 0f); setBounds(0, 0, 1920, 1080) }.draw(Canvas(b))
        val l = InlayLight(Design.BRAND_ACCENT)
        for ((x, y) in listOf(1500 to 700, 1700 to 300, 1300 to 950)) { val sum = FloatArray(3); for (j in -32 until 32) for (i in -32 until 32) { val c = b.getPixel(x + i, y + j); sum[0] += Color.red(c); sum[1] += Color.green(c); sum[2] += Color.blue(c) }
            val want = l.at((x - 960) / 1080f, (y - 540) / 1080f, InlayLight.STILL); for (i in 0..2) assertEquals("colour $i at $x, $y", want[1 + i], sum[i] / 4096, 1.2f) } }

    @Test fun itMovesOnlyWhereItMay() { fun look(moving: Boolean): Int { val b = Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888); Backdrop(Design.BRAND_ACCENT).apply { setBounds(0, 0, 480, 270); wanders = moving }.draw(Canvas(b)); val p = IntArray(480 * 270); b.getPixels(p, 0, 480, 0, 0, 480, 270); return p.contentHashCode() }
        val one = look(true); val still = look(false); org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(4)); assertNotEquals("it wanders", one, look(true)); assertEquals("it stands still", still, look(false)) }

    /** What it costs on this computer; the Odin's own number is in the change ledger. */
    @Test fun aPictureIsQuick() { val l = InlayLight(Design.BRAND_ACCENT); val dots = ShortArray(240 * 135 * 4); repeat(20) { l.paint(dots, 240, 135, 1.78f, it.toDouble(), null, FloatArray(240 * 135)) }; val t = System.nanoTime(); repeat(20) { l.paint(dots, 240, 135, 1.78f, it.toDouble(), null, FloatArray(240 * 135)) }; val ms = (System.nanoTime() - t) / 2e7; println("light: %.2f ms a picture".format(ms)); assertTrue("$ms ms", ms < 40) }
}
