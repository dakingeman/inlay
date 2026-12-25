package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Normal to Split and back is one calm movement: it starts and ends exactly on the two keyboards, never turns back, and a press ends it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi")
class PartingTest {
    /** One task at a time: idleFor runs a whole animation in one go. */
    private fun idle(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper()); val end = android.os.SystemClock.uptimeMillis() + ms
        while (true) { val next = looper.nextScheduledTaskTime.toMillis(); if (next == 0L || next > end) break; looper.runOneTask() }
        val left = end - android.os.SystemClock.uptimeMillis(); if (left > 0) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(left))
    }
    private val base = KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION, picture = PictureChoice.HANDHELD)

    private fun keyboard(): KeyGridView {
        val a = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = KeyGridView(a).apply { applySettings(base) }
        a.setContentView(android.widget.FrameLayout(a).apply { addView(v, android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM)) }); idle(500)
        return v
    }
    private fun picture(v: KeyGridView) = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }

    /** Steps to the end, one frame at a time: how far apart the halves are at each. */
    private fun steps(v: KeyGridView, name: String): List<Float> {
        val out = File("build/visuals-trial").takeIf { it.exists() }?.let { File("build/parting/$name").apply { deleteRecursively(); mkdirs() } }
        return (0..30).map { i ->
            out?.let { d -> File(d, "%02d.png".format(i)).outputStream().use { o -> picture(v).compress(Bitmap.CompressFormat.PNG, 100, o) } }
            v.apartForCheck.also { idle(16) }
        }
    }

    @Test fun itPartsAndClosesInOneMovement() {
        val v = keyboard(); val normal = picture(v)
        v.applySettings(base.copy(split = true)); idle(1)
        val open = steps(v, "open")
        assertTrue("moving: $open", open.count { it > 0f && it < 1f } >= 5)
        assertEquals("never back or past", open.sorted(), open); assertEquals(1f, open.last()); assertTrue(v.splitOnForCheck())
        v.applySettings(base); idle(1)
        val close = steps(v, "close")
        assertEquals("never back or past", close.sortedDescending(), close); assertEquals(0f, close.last()); assertTrue(!v.splitOnForCheck())
        assertTrue("back to the very same keyboard", picture(v).sameAs(normal))
    }

    @Test fun theSameHeightInAllThreeWays() {
        val v = keyboard()
        for (size in 0..2) for (numbers in listOf(false, true)) for (fewer in listOf(false, true)) {
            val s = base.copy(sizeLevel = size, numberRow = numbers, leanKeys = fewer)
            val heights = listOf(s, s.copy(split = true), s.copy(split = true, twoStick = true)).map { v.applySettings(it); idle(400); v.height }
            assertEquals("size $size, number row $numbers, fewer keys $fewer: $heights", 1, heights.distinct().size)
        }
    }

    @Test fun aPressOrANewSwitchNeverWaits() {
        val v = keyboard()
        v.applySettings(base.copy(split = true)); idle(48); v.finishLight()
        assertEquals("a press: there at once", 1f, v.apartForCheck)
        v.applySettings(base); idle(48); val mid = v.apartForCheck; assertTrue("closing: $mid", mid > 0f && mid < 1f)
        v.applySettings(base.copy(split = true)); assertEquals("turned round from where it was", mid, v.apartForCheck, 0.001f)
        idle(600); assertEquals(1f, v.apartForCheck)
        v.applySettings(base); idle(48); v.finishLight(); idle(50)
        assertTrue("closed at once", !v.splitOnForCheck()); assertEquals(null, v.keptIsStaleForCheck())
    }
}
