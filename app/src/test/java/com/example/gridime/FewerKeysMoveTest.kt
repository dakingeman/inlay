package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import kotlin.math.abs
import kotlin.math.roundToInt

/** What's new, Fewer keys: one keyboard turns into the other, and pressing back and forth never makes it jump (Emre, 27 Dec 2026). */
class FewerKeysMoveTest : StageRig() {
    private val R1 = KeyEvent.KEYCODE_BUTTON_R1
    private fun open(s: KeyboardSettings = base): Pair<NewsActivity, FewerHero> { val a = news(s); idle(300); until<FewerHero>(a); idle(200); return a to a.shown!!.hero as FewerHero }
    private fun picture(h: FewerHero) = Bitmap.createBitmap(h.width, h.height, Bitmap.Config.ARGB_8888).also { h.draw(Canvas(it)) }
    /** Settled on [few], by hand (from then on it doesn't play by itself). */
    private fun settle(a: StageActivity, h: FewerHero, few: Boolean) { tap(a, R1, 30); if (h.few != few) tap(a, R1, 30); idle(700); assertEquals(few, h.few); assertEquals(if (few) 1f else 0f, h.part, 0f) }

    /** Letters stand on exactly the same places on both, on every screen: otherwise they would ghost on the way. */
    @Test fun theLettersAreTheSame() { val bad = mutableListOf<String>()
        for (q in listOf("w835dp-h469dp-land-368dpi", "w480dp-h312dp-land-xhdpi", "w620dp-h540dp-land-xhdpi", "w360dp-h740dp-port-xxhdpi", "w740dp-h360dp-land-xxhdpi", "w538dp-h444dp-land-369dpi", "w960dp-h540dp-land-xhdpi"))
            for ((name, s) in listOf("plain" to base, "largest" to base.copy(sizeLevel = 2), "numbers" to base.copy(numberRow = true), "two sticks" to base.copy(split = true, twoStick = true), "classic" to base.copy(layout = KeyLayout.CLASSIC), "see-through" to base.copy(toneIndex = Palette.tones.indexOfFirst { it.clear }))) {
                RuntimeEnvironment.setQualifiers(q); val (a, h) = open(s); settle(a, h, false); val all = picture(h); settle(a, h, true); val less = picture(h); val down = ((h.kb.height - h.lean.height) * h.kb.scaleX).roundToInt()
                if (h.kb.fit != h.lean.fit || h.kb.width != h.lean.width) bad += "$q $name: another size"
                // the first two rows of letters, whole: from under the top corners to half way down the smaller keyboard
                var off = 0; val y0 = h.kb.top + (20 * h.resources.displayMetrics.density).toInt(); val y1 = h.kb.top + (h.lean.height * h.kb.scaleX * .5f).toInt()
                for (y in y0 until y1 step 3) for (x in h.kb.left + 4 until h.width - h.kb.left - 4 step 3) { val p = all.getPixel(x, y); val r = less.getPixel(x, y + down); if ((0..24 step 8).any { abs((p shr it and 255) - (r shr it and 255)) > 3 }) off++ }
                if (off > 0) bad += "$q $name: $off points differ (down $down)"; a.finish() }
        assertTrue(bad.joinToString("\n"), bad.isEmpty()) }

    /** Pressed as fast as anyone can, at every moment of the way: it answers in the next frame, never jumps, and always has its whole frame. */
    @Test fun backAndForth() { val (a, h) = open(); settle(a, h, false); val names = a.shown!!.names!!
        val edge = picture(h).getPixel(h.width / 2, h.kb.top); assertNotEquals(0, edge); val less = ((h.kb.height - h.lean.height) * h.kb.scaleX).roundToInt(); assertTrue(less > 40)
        for (gap in listOf(24L, 48L, 72L, 104L, 160L, 240L)) { var was = h.part
            repeat(12) { n -> send(a, R1, true); assertTrue("$gap: answers", h.few == (n % 2 == 0)); val to = if (h.few) 1f else 0f; var t = 0L
                while (t < gap) { if (t == 24L) send(a, R1, false); idle(8); t += 8; val p = h.part
                    assertTrue("$gap: goes where the press said, $was to $p", abs(to - p) < abs(to - was) || p == to); assertTrue("$gap: a jump, $was to $p", abs(p - was) < .3f)
                    if (t % 16 == 0L) { val b = picture(h); val y = h.kb.top + (less * p); val near = (-1..1).map { b.getPixel(h.width / 2, (y + it).roundToInt().coerceAtLeast(0)) }; assertTrue("$gap: no frame at $p", near.any { c -> c ushr 24 == 255 && (0..16 step 8).all { abs((c shr it and 255) - (edge shr it and 255)) < 40 } })
                        assertEquals("$gap: something above it", 0, b.getPixel(h.width / 2, (y - 3).roundToInt().coerceAtLeast(0)).let { if (y < 4) 0 else it }); b.recycle() }
                    was = p } } 
            idle(300); assertEquals("$gap: ends on the last press", 0f, h.part, 0f) }
        send(a, R1, true); idle(200); assertTrue("there in a fifth of a second", h.part > .95f); assertEquals(1, names.on); idle(150); assertEquals(1f, h.part, 0f) }

    /** With Android's animations off it is simply there. */
    @Test fun still() { val (a, h) = open(); h.stop(); h.start(true); assertEquals(1f, h.part, 0f); send(a, R1, true); assertEquals(0f, h.part, 0f) }

    /** See-through keys never get brighter or darker on the way: a band through the letters shows the same light at every moment. */
    @Test fun seeThrough() { val (a, h) = open(base.copy(toneIndex = Palette.tones.indexOfFirst { it.clear })); settle(a, h, false); val less = (h.kb.height - h.lean.height) * h.kb.scaleX; val y = h.kb.top + (h.lean.height * h.kb.scaleX * .5f).toInt(); val from = 20; val to = h.width - 20
        val band = (h.lean.height * h.kb.scaleX * .1f).toInt()
        fun light(b: Bitmap, y: Int) = (y - band..y + band).sumOf { row -> (from until to).sumOf { x -> val c = b.getPixel(x, row); (((c shr 8) and 255) * (c ushr 24) / 255).toLong() } }
        val rest = light(picture(h), y); assertTrue(rest > 0); var ways = 0
        send(a, R1, true); repeat(12) { idle(16); val b = picture(h); val low = (less * h.part).roundToInt(); val off = (-2..2).minOf { abs(light(b, y + low + it) - rest) }; assertTrue("${h.part}: $off of $rest", off < rest * .012); if (h.part != 1f) ways++ }; assertTrue(ways > 5) }

    /** The way there, moment by moment, to look at. Touch build/light-shots. */
    @Test fun shots() { org.junit.Assume.assumeTrue(java.io.File("build/light-shots").exists()); val out = java.io.File("build/light-shots-out").apply { mkdirs() }
        for ((n, q) in listOf("odin" to "w833dp-h468dp-land-369dpi", "phone" to "w360dp-h740dp-port-xhdpi", "43" to "w480dp-h312dp-land-xhdpi")) for ((m, s) in listOf("own" to base, "clear" to base.copy(toneIndex = Palette.tones.indexOfFirst { it.clear }))) { RuntimeEnvironment.setQualifiers(q); val (a, h) = open(s); settle(a, h, false); val v = a.window.decorView
            fun save(i: Int) { val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); out.resolve("fewer-$n-$m-$i.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            save(0); send(a, R1, true); for (i in 1..5) { idle(if (i == 5) 400 else 24); save(i) }; a.finish() } }

}
