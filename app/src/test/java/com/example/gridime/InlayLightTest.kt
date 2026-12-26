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

/** Inlay's light is the one Emre locked: measured against the recipe's own numbers (LOCKED-light, 26 Dec 2026). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class InlayLightTest {
    /** Second, x, y; how much light; red, green, blue in shades, before the grain. For the highlight #72D6E8. */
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

    @Test fun itIsTheLockedLight() { val l = InlayLight(Design.BRAND_ACCENT)
        for (v in locked) { val at = l.at(v[1], v[2], v[0].toDouble()); assertEquals("light at ${v.toList()}", v[3], at[0], .01f); for (i in 0..2) assertEquals("colour $i at ${v.toList()}", v[4 + i], at[1 + i], 1f) } }

    @Test fun theLastPictureIsTheFirst() { val l = InlayLight(Design.BRAND_ACCENT); for (x in listOf(-.8f, 0f, .5f)) assertEquals(l.at(x, .1f, 0.0)[0], l.at(x, .1f, 23.9999)[0], .001f) }

    /** On the screen, away from the calm behind the words: the recipe's colours, and the grain neither brightens nor tints them. */
    @Test fun thePageShowsIt() { val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888); Backdrop(Design.BRAND_ACCENT).apply { setBounds(0, 0, 1920, 1080) }.draw(Canvas(b))
        val l = InlayLight(Design.BRAND_ACCENT)
        for ((x, y) in listOf(1500 to 700, 1700 to 300, 1300 to 950)) { val sum = FloatArray(3); for (j in -32 until 32) for (i in -32 until 32) { val c = b.getPixel(x + i, y + j); sum[0] += Color.red(c); sum[1] += Color.green(c); sum[2] += Color.blue(c) }
            val want = l.at((x - 960) / 1080f, (y - 540) / 1080f, InlayLight.STILL); for (i in 0..2) assertEquals("colour $i at $x, $y", want[1 + i], sum[i] / 4096, 1.2f) } }

    @Test fun itMovesOnlyWhereItMay() { fun look(moving: Boolean): Int { val b = Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888); Backdrop(Design.BRAND_ACCENT).apply { setBounds(0, 0, 480, 270); wanders = moving }.draw(Canvas(b)); val p = IntArray(480 * 270); b.getPixels(p, 0, 480, 0, 0, 480, 270); return p.contentHashCode() }
        val one = look(true); val still = look(false); org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(4)); assertNotEquals("it wanders", one, look(true)); assertEquals("it stands still", still, look(false)) }

    /** What it costs on this computer; the Odin's own number is in the change ledger. */
    @Test fun aPictureIsQuick() { val l = InlayLight(Design.BRAND_ACCENT); val dots = ShortArray(240 * 135 * 4); repeat(20) { l.paint(dots, 240, 135, 1.78f, it.toDouble(), null, FloatArray(240 * 135)) }; val t = System.nanoTime(); repeat(20) { l.paint(dots, 240, 135, 1.78f, it.toDouble(), null, FloatArray(240 * 135)) }; val ms = (System.nanoTime() - t) / 2e7; println("light: %.2f ms a picture".format(ms)); assertTrue("$ms ms", ms < 40) }
}
